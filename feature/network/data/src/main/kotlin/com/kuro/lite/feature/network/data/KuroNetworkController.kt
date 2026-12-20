package com.kuro.lite.feature.network.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.network.domain.DnsDecision
import com.kuro.lite.feature.network.domain.DnsMode
import com.kuro.lite.feature.network.domain.KuroDnsPolicy
import com.kuro.lite.feature.network.domain.NetworkSnapshot
import com.kuro.lite.feature.network.domain.NetworkTransport
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Coordinates adaptive Private DNS (DoT) across public captive-portal Wi-Fi, port-853-blocked
 * hotspots, home Wi-Fi, and cellular networks without breaking connectivity.
 */
object KuroNetworkController {
    private const val TAG = "KuroNetwork"
    private const val DOT_PORT = 853
    private const val PROBE_TIMEOUT_MS = 2_000
    private const val PRIVATE_DNS_MODE_KEY = "private_dns_mode"
    private const val PRIVATE_DNS_SPECIFIER_KEY = "private_dns_specifier"

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kuro-network").apply { isDaemon = true }
    }

    @Volatile private var callbackRegistered = false
    @Volatile private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var fallbackNetworkId: Long? = null
    @Volatile private var activeNetwork: Network? = null
    @Volatile private var lastLoggedNetworkState: String? = null

    fun start(context: Context) {
        if (callbackRegistered) return
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeNetwork = network
                reconcileNow(app, forceProbe = false)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                activeNetwork = network
                reconcileNow(app, forceProbe = false)
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                activeNetwork = network
                reconcileNow(app, forceProbe = false)
            }

            override fun onLost(network: Network) {
                if (activeNetwork == network) {
                    activeNetwork = null
                }
                if (fallbackNetworkId == network.networkHandle) {
                    fallbackNetworkId = null
                }
                reconcileNow(app, forceProbe = false)
            }
        }

        try {
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
            callbackRegistered = true
            reconcileNow(app, forceProbe = false)
        } catch (t: Throwable) {
            Log.e(TAG, "REGISTER_CALLBACK_FAILED: ${t.message}", t)
        }
    }

    fun stop(context: Context) {
        val cb = networkCallback ?: return
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        try {
            cm.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
        networkCallback = null
        callbackRegistered = false
    }

    fun isAuthorizedFallbackActive(context: Context): Boolean {
        val fb = fallbackNetworkId ?: return false
        val mode = readDnsMode(context)
        return fb > 0L && mode == DnsMode.OPPORTUNISTIC
    }

    fun reconcileNow(context: Context, forceProbe: Boolean = false) {
        val app = context.applicationContext
        executor.execute {
            try {
                val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@execute
                val network = cm.activeNetwork ?: activeNetwork
                val caps = network?.let { cm.getNetworkCapabilities(it) }
                val lp = network?.let { cm.getLinkProperties(it) }
                val networkId = network?.networkHandle ?: -1L
                val transport = resolveTransport(caps)

                if (forceProbe && network != null && caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) {
                    probeAndRestoreStrict(app, network, networkId, transport, "forced_reconcile")
                    return@execute
                }

                val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                val hasCaptivePortal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
                val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
                val netSignature = "$transport|$vpnActive|$hasCaptivePortal|$isValidated"
                if (lastLoggedNetworkState != netSignature) {
                    lastLoggedNetworkState = netSignature
                    KuroTelemetry.logEvent(
                        app,
                        "network_changed",
                        mapOf(
                            "transport" to transport.name,
                            "vpn" to vpnActive.toString(),
                            "captivePortal" to hasCaptivePortal.toString(),
                            "validated" to isValidated.toString(),
                            "metered" to metered.toString()
                        ),
                        source = "network"
                    )
                }
                val privateDnsBroken = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    lp?.isPrivateDnsActive == true &&
                    hasInternet &&
                    !isValidated &&
                    !hasCaptivePortal

                val snapshot = NetworkSnapshot(
                    networkId = networkId,
                    transport = transport,
                    hasInternet = hasInternet,
                    isValidated = isValidated,
                    hasCaptivePortal = hasCaptivePortal,
                    isPrivateDnsBroken = privateDnsBroken,
                    currentMode = readDnsMode(app),
                    currentSpecifier = readDnsSpecifier(app)
                )

                when (val decision = KuroDnsPolicy.evaluate(snapshot, fallbackNetworkId)) {
                    is DnsDecision.FallbackToOpportunistic -> {
                        applyOpportunistic(app, networkId, decision.reason, transport)
                    }
                    is DnsDecision.ProbeAndEnforceStrict -> {
                        probeAndRestoreStrict(app, network, networkId, transport, decision.reason)
                    }
                    is DnsDecision.EnforceStrictProvider -> {
                        applyStrictProvider(app, decision.hostname, decision.reason, transport, 0L)
                    }
                    DnsDecision.KeepCurrent -> Unit
                }
            } catch (t: Throwable) {
                Log.e(TAG, "RECONCILE_FAILED: ${t.message}", t)
            }
        }
    }

    fun simulateCaptivePortalForDebugTest(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: activeNetwork
            val caps = network?.let { cm?.getNetworkCapabilities(it) }
            val networkId = network?.networkHandle ?: 999L
            val transport = resolveTransport(caps)
            applyOpportunistic(app, networkId, "debug_captive_portal_test", transport)
        }
    }

    private fun applyOpportunistic(
        context: Context,
        networkId: Long,
        reason: String,
        transport: NetworkTransport
    ) {
        fallbackNetworkId = networkId
        val ok = writeGlobalString(context, PRIVATE_DNS_MODE_KEY, "opportunistic")
        if (!ok) {
            Log.e(TAG, "WRITE_PRIVATE_DNS_FAILED: mode=opportunistic")
        } else {
            Log.i(TAG, "DNS_FALLBACK: mode=opportunistic reason=$reason transport=$transport")
        }
        KuroTelemetry.logEvent(
            context,
            "network_dns_fallback",
            mapOf("reason" to reason, "transport" to transport.name, "applied" to ok)
        )
    }

    private fun probeAndRestoreStrict(
        context: Context,
        network: Network?,
        networkId: Long,
        transport: NetworkTransport,
        reason: String
    ) {
        val startMs = System.currentTimeMillis()
        var chosen: String? = null
        for (provider in KuroDnsPolicy.TRUSTED_DOT_PROVIDERS) {
            if (probeDotPort853(network, provider)) {
                chosen = provider
                break
            }
        }
        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)

        if (chosen != null) {
            applyStrictProvider(context, chosen, reason, transport, elapsedMs)
        } else {
            fallbackNetworkId = networkId
            val ok = writeGlobalString(context, PRIVATE_DNS_MODE_KEY, "opportunistic")
            if (!ok) {
                Log.e(TAG, "WRITE_PRIVATE_DNS_FAILED: mode=opportunistic_probe_fail")
            } else {
                Log.w(TAG, "DNS_FALLBACK_PROBE_FAILED: keeping opportunistic on networkId=$networkId")
            }
            KuroTelemetry.logEvent(
                context,
                "network_dns_fallback",
                mapOf("reason" to "dot_port_853_blocked", "transport" to transport.name, "applied" to ok)
            )
        }
    }

    private fun applyStrictProvider(
        context: Context,
        hostname: String,
        reason: String,
        transport: NetworkTransport,
        latencyMs: Long
    ) {
        val specOk = writeGlobalString(context, PRIVATE_DNS_SPECIFIER_KEY, hostname)
        val modeOk = writeGlobalString(context, PRIVATE_DNS_MODE_KEY, "hostname")
        val ok = specOk && modeOk
        if (ok) {
            fallbackNetworkId = null
            Log.i(TAG, "DNS_RESTORED: provider=$hostname reason=$reason latencyMs=$latencyMs")
        } else {
            Log.e(TAG, "WRITE_PRIVATE_DNS_FAILED: provider=$hostname")
        }
        KuroTelemetry.logEvent(
            context,
            "network_dns_restored",
            mapOf(
                "provider" to hostname,
                "transport" to transport.name,
                "reason" to reason,
                "latencyMs" to latencyMs,
                "applied" to ok
            )
        )
    }

    private fun probeDotPort853(network: Network?, host: String): Boolean {
        val socket = try {
            network?.socketFactory?.createSocket() ?: Socket()
        } catch (_: Exception) {
            return false
        }
        return try {
            socket.connect(InetSocketAddress(host, DOT_PORT), PROBE_TIMEOUT_MS)
            true
        } catch (_: Exception) {
            false
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun resolveTransport(caps: NetworkCapabilities?): NetworkTransport = when {
        caps == null -> NetworkTransport.NONE
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.CELLULAR
        else -> NetworkTransport.OTHER
    }

    private fun readDnsMode(context: Context): DnsMode =
        KuroDnsPolicy.parseMode(
            try {
                Settings.Global.getString(context.contentResolver, PRIVATE_DNS_MODE_KEY)
            } catch (_: Exception) {
                null
            }
        )

    private fun readDnsSpecifier(context: Context): String? = try {
        Settings.Global.getString(context.contentResolver, PRIVATE_DNS_SPECIFIER_KEY)
    } catch (_: Exception) {
        null
    }

    private fun writeGlobalString(context: Context, key: String, value: String): Boolean = try {
        Settings.Global.putString(context.contentResolver, key, value)
    } catch (_: Exception) {
        false
    }
}
