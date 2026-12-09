package com.kuro.lite.feature.network.domain

enum class DnsMode {
    HOSTNAME,
    OPPORTUNISTIC,
    OFF,
    UNKNOWN
}

enum class NetworkTransport {
    WIFI,
    CELLULAR,
    OTHER,
    NONE
}

data class NetworkSnapshot(
    val networkId: Long,
    val transport: NetworkTransport,
    val hasInternet: Boolean,
    val isValidated: Boolean,
    val hasCaptivePortal: Boolean,
    val isPrivateDnsBroken: Boolean,
    val currentMode: DnsMode,
    val currentSpecifier: String?
)

sealed interface DnsDecision {
    data class FallbackToOpportunistic(val reason: String) : DnsDecision
    data class ProbeAndEnforceStrict(val reason: String) : DnsDecision
    data class EnforceStrictProvider(val hostname: String, val reason: String) : DnsDecision
    data object KeepCurrent : DnsDecision
}

object KuroDnsPolicy {
    val TRUSTED_DOT_PROVIDERS: List<String> = listOf(
        "adult-filter-dns.cleanbrowsing.org",
        "family.cloudflare-dns.com",
        "family.adguard-dns.com"
    )

    val TRUSTED_DOT_PROVIDER_SET: Set<String> = TRUSTED_DOT_PROVIDERS.toSet()

    fun parseMode(rawMode: String?): DnsMode = when (rawMode?.lowercase()) {
        "hostname" -> DnsMode.HOSTNAME
        "opportunistic" -> DnsMode.OPPORTUNISTIC
        "off" -> DnsMode.OFF
        else -> DnsMode.UNKNOWN
    }

    fun evaluate(
        snapshot: NetworkSnapshot,
        fallbackNetworkId: Long?
    ): DnsDecision {
        if (!snapshot.hasInternet || snapshot.transport == NetworkTransport.NONE) {
            return DnsDecision.KeepCurrent
        }

        if (snapshot.hasCaptivePortal || snapshot.isPrivateDnsBroken) {
            if (snapshot.currentMode == DnsMode.OPPORTUNISTIC) {
                return DnsDecision.KeepCurrent
            }
            val reason = if (snapshot.hasCaptivePortal) "captive_portal" else "private_dns_broken"
            return DnsDecision.FallbackToOpportunistic(reason)
        }

        if (snapshot.currentMode == DnsMode.OFF) {
            return DnsDecision.ProbeAndEnforceStrict("manual_off_detected")
        }

        if (snapshot.currentMode == DnsMode.HOSTNAME &&
            snapshot.currentSpecifier !in TRUSTED_DOT_PROVIDER_SET
        ) {
            return DnsDecision.ProbeAndEnforceStrict("untrusted_dns_host")
        }

        if (snapshot.currentMode == DnsMode.OPPORTUNISTIC) {
            if (snapshot.isValidated && snapshot.networkId != fallbackNetworkId) {
                return DnsDecision.ProbeAndEnforceStrict("network_changed_or_validated")
            }
            if (snapshot.transport == NetworkTransport.CELLULAR) {
                return DnsDecision.ProbeAndEnforceStrict("cellular_recovery")
            }
            return DnsDecision.KeepCurrent
        }

        if (snapshot.currentMode == DnsMode.HOSTNAME &&
            snapshot.currentSpecifier in TRUSTED_DOT_PROVIDER_SET
        ) {
            return DnsDecision.KeepCurrent
        }

        return DnsDecision.ProbeAndEnforceStrict("unknown_dns_mode")
    }

    fun selectProvider(probeResults: Map<String, Boolean>): String? =
        TRUSTED_DOT_PROVIDERS.firstOrNull { probeResults[it] == true }
}
