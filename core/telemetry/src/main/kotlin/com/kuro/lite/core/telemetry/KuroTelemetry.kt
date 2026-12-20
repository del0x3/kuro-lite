package com.kuro.lite.core.telemetry

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Local On-Device Forensic Telemetry v3 (0% cloud, unlimited local history, no rotation/pruning).
 * Hydrates existing daily logs (v1/v2/v3) on restart and writes asynchronously to `files/telemetry/`.
 */
object KuroTelemetry {
    private const val DIR_NAME = "telemetry"
    private const val SCREENTIME_INTERVAL_MS = 5L * 60L * 1000L
    private const val INTEGRITY_INTERVAL_MS = 3L * 60L * 1000L
    private const val COVERAGE_WRITE_INTERVAL_MS = 2L * 60L * 1000L
    private const val IMPULSE_WINDOW_MS = 60_000L
    private const val IMPULSE_THRESHOLD = 3
    private const val BLOCK_EPISODE_WINDOW_MS = 5_000L
    private const val POST_BLOCK_WINDOW_MS = 120_000L
    private const val SUMMARY_THROTTLE_MS = 30_000L
    private const val EXPECTED_HOME_PACKAGE = "com.kuro.launcher"

    const val INTERACTION_CLICK = 1
    const val INTERACTION_LONG_CLICK = 2
    const val INTERACTION_SCROLL = 3
    const val INTERACTION_TEXT_EDIT = 4

    private val DEFAULT_IGNORED_PACKAGES = setOf(
        "com.kuro.lite",
        "com.kuro.launcher",
        "com.sec.android.app.launcher",
        "com.android.systemui"
    )
    private val LAUNCHER_PACKAGES = setOf(
        "com.kuro.launcher",
        "com.sec.android.app.launcher",
        "com.android.systemui"
    )

    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kuro-telemetry").apply { isDaemon = true }
    }
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val lastScreenTimeCaptureMs = AtomicLong(0L)
    private val lastIntegrityCheckMs = AtomicLong(0L)

    private val activeClicks = AtomicInteger(0)
    private val activeLongClicks = AtomicInteger(0)
    private val activeScrolls = AtomicInteger(0)
    private val activeTextEdits = AtomicInteger(0)

    private data class PendingPostBlock(val target: String, val reason: String, val blockedAtMs: Long)

    // In-memory state owned exclusively by the single-threaded writer executor
    private var hydratedDate = ""
    private var cachedBlockedDay: BlockedAttemptsDay? = null
    private var cachedEvents = mutableListOf<TelemetryEventRecord>()
    private var cachedSessions = mutableListOf<TelemetrySessionRecord>()
    private var cachedBrowserVisits = mutableListOf<BrowserVisitRecord>()
    private var cachedScreenTime: Map<String, Long> = emptyMap()
    private var cachedCoverage: CollectorCoverageDay? = null

    private var activePkg: String? = null
    private var activePkgStartMs: Long = 0L
    private var activePkgAfterUnlock: Boolean = false
    private var activePkgDuringEmergency: Boolean = false
    private var activePkgFrom: String = ""
    private var activePkgVia: String = "unknown"
    private var lastClosedPkg: String = ""

    private var activeBrowserHost: String? = null
    private var activeBrowserPath: String = "/"
    private var activeBrowserTitle: String = ""
    private var activeBrowserReferrer: String = ""
    private var activeBrowserNavType: String = "link"
    private var activeBrowserFullUrl: String = ""
    private var activeBrowserStartMs: Long = 0L
    private var activeBrowserIsPdf: Boolean = false

    private var lastUnlockAtMs: Long = 0L
    private var lastSummaryWrittenAtMs: Long = 0L
    private var lastCoverageWrittenAtMs: Long = 0L
    private val recentBlockedTimestampsMs = ArrayDeque<Long>()
    private var lastImpulseBurstLoggedAtMs: Long = 0L
    private val lastEpisodeByKey = mutableMapOf<String, Long>()
    private var pendingPostBlock: PendingPostBlock? = null
    private val mismatchLoggedHourByPkg = mutableMapOf<String, String>()

    private var lastClickedNotifPkg: String? = null
    private var lastClickedNotifAtMs: Long = 0L
    private val recentPostedNotifByPkg = mutableMapOf<String, Long>()

    private var lastDnsTamperState: String? = null
    private var lastBrowserRoleTamperPkg: String? = null
    private var lastHomeRoleTamperPkg: String? = null
    private var lastSecureSettingsRevokedLogged: Boolean = false
    private var lastAdbState: String? = null
    private var lastVpnState: String? = null
    private var lastAirplaneState: String? = null
    private var lastHealthSignature: String? = null
    private var lastHealthDate: String = ""
    private var lastAdminActive: Boolean? = null
    private var lastUsageAccess: Boolean? = null
    private var lastNotifAccess: Boolean? = null

    fun recordInteraction(kind: Int) {
        if (activePkg == null) return
        when (kind) {
            INTERACTION_CLICK -> activeClicks.incrementAndGet()
            INTERACTION_LONG_CLICK -> activeLongClicks.incrementAndGet()
            INTERACTION_SCROLL -> activeScrolls.incrementAndGet()
            INTERACTION_TEXT_EDIT -> activeTextEdits.incrementAndGet()
        }
    }

    fun logEvent(
        context: Context,
        type: String,
        details: Map<String, Any?> = emptyMap(),
        source: String = "l1"
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        val detailStrings = details.entries.associate { (k, v) -> k to (v?.toString() ?: "null") }
        writer.execute {
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            appendEventInternal(
                dir = dir,
                nowMs = nowMs,
                date = date,
                timeStr = zdt.toLocalTime().format(timeFormatter),
                tz = zone.id,
                type = type,
                source = source,
                details = detailStrings
            )
            val highPriority = type.startsWith("alarm_") ||
                type.startsWith("night_") ||
                type.startsWith("emergency_") ||
                type.startsWith("collector_") ||
                type == "post_block_action" ||
                type == "health_snapshot"
            if (highPriority || nowMs - lastSummaryWrittenAtMs >= SUMMARY_THROTTLE_MS) {
                writeSummaryInternal(dir, date, nowMs)
            }
        }
    }

    fun recordBlockedAttempt(
        context: Context,
        target: String,
        reason: String,
        afterUnlock: Boolean = false
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)

            val episodeKey = "$target|$reason"
            val prevEpisodeAt = lastEpisodeByKey[episodeKey] ?: 0L
            val isNewEpisode = (nowMs - prevEpisodeAt) > BLOCK_EPISODE_WINDOW_MS
            lastEpisodeByKey[episodeKey] = nowMs
            if (isNewEpisode) {
                pendingPostBlock = PendingPostBlock(target = target, reason = reason, blockedAtMs = nowMs)
            }

            val secSinceUnlock = if (lastUnlockAtMs > 0L && nowMs >= lastUnlockAtMs) {
                (nowMs - lastUnlockAtMs) / 1000L
            } else {
                -1L
            }

            appendEventInternal(
                dir = dir,
                nowMs = nowMs,
                date = date,
                timeStr = timeStr,
                tz = zone.id,
                type = "guard_denied",
                source = "l1",
                details = mapOf(
                    "target" to target,
                    "reason" to reason,
                    "afterUnlock" to afterUnlock.toString(),
                    "secSinceUnlock" to secSinceUnlock.toString(),
                    "episode" to isNewEpisode.toString()
                )
            )

            if (isNewEpisode) {
                while (recentBlockedTimestampsMs.isNotEmpty() && nowMs - recentBlockedTimestampsMs.first() > IMPULSE_WINDOW_MS) {
                    recentBlockedTimestampsMs.removeFirst()
                }
                recentBlockedTimestampsMs.addLast(nowMs)
                if (recentBlockedTimestampsMs.size >= IMPULSE_THRESHOLD && nowMs - lastImpulseBurstLoggedAtMs >= IMPULSE_WINDOW_MS) {
                    lastImpulseBurstLoggedAtMs = nowMs
                    appendEventInternal(
                        dir = dir,
                        nowMs = nowMs,
                        date = date,
                        timeStr = timeStr,
                        tz = zone.id,
                        type = "impulse_burst",
                        source = "l1",
                        details = mapOf(
                            "target" to target,
                            "countIn60s" to recentBlockedTimestampsMs.size.toString(),
                            "secSinceUnlock" to secSinceUnlock.toString()
                        )
                    )
                }
            }

            val prev = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val updated = TelemetryAggregator.recordBlockedAttempt(
                current = prev,
                hour = zdt.hour,
                target = target,
                reason = reason,
                timeStr = timeStr,
                isNewEpisode = isNewEpisode
            )
            cachedBlockedDay = updated
            writeTextAtomic(File(dir, "blocked_attempts_$date.json"), TelemetryAggregator.encodeBlockedAttemptsJson(updated))
            writeSummaryInternal(dir, date, nowMs)
        }
    }

    fun recordBrowserBlocked(context: Context, rawUrl: String?, reason: String = "POLICY_BLOCKED") {
        val host = TelemetryAggregator.sanitizeHost(rawUrl)
        val path = TelemetryAggregator.sanitizePath(rawUrl)
        logEvent(
            context,
            "browser_blocked",
            mapOf("host" to host, "path" to path, "url" to (rawUrl ?: "").take(512), "reason" to reason),
            source = "browser"
        )
    }

    fun recordDownloadBlocked(context: Context, fileName: String, reason: String) {
        logEvent(context, "download_blocked", mapOf("file" to fileName.take(128), "reason" to reason), source = "browser")
    }

    fun recordBrowserDownloadStarted(context: Context, fileName: String, rawUrl: String?, mimeType: String?) {
        logEvent(
            context,
            "download_started",
            mapOf(
                "file" to fileName.take(128),
                "host" to TelemetryAggregator.sanitizeHost(rawUrl),
                "mime" to (mimeType ?: "unknown")
            ),
            source = "browser"
        )
    }

    fun recordBrowserExternalRedirect(context: Context, targetPkg: String, scheme: String, isPaymentLike: Boolean) {
        logEvent(
            context,
            if (isPaymentLike) "payment_redirect" else "browser_external_redirect",
            mapOf("targetPkg" to targetPkg, "scheme" to scheme, "payment" to isPaymentLike.toString()),
            source = "browser"
        )
    }

    fun recordBrowserHostTransition(context: Context, rawHostOrUrl: String, isPdf: Boolean = false) {
        recordBrowserVisitTransition(
            context = context,
            rawUrl = rawHostOrUrl,
            title = "",
            referrerHost = "",
            navType = "link",
            isPdf = isPdf
        )
    }

    fun recordBrowserVisitTransition(
        context: Context,
        rawUrl: String,
        title: String = "",
        referrerHost: String = "",
        navType: String = "link",
        isPdf: Boolean = false
    ) {
        val host = if (rawUrl.contains("://")) {
            TelemetryAggregator.sanitizeHost(rawUrl)
        } else {
            rawUrl.trim().lowercase().trimEnd('.').ifBlank { "unknown" }
        }
        val path = if (rawUrl.contains("://")) TelemetryAggregator.sanitizePath(rawUrl) else "/"
        val cleanTitle = title.trim().take(200)
        val cleanUrl = rawUrl.trim().take(512)
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            if (activeBrowserHost == host && activeBrowserPath == path && activeBrowserIsPdf == isPdf) {
                if (cleanTitle.isNotEmpty() && activeBrowserTitle.isEmpty()) {
                    activeBrowserTitle = cleanTitle
                }
                return@execute
            }
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            flushBrowserSessionInternal(dir, nowMs)
            activeBrowserHost = host
            activeBrowserPath = path
            activeBrowserTitle = cleanTitle
            activeBrowserReferrer = referrerHost.trim().lowercase().take(120)
            activeBrowserNavType = navType
            activeBrowserFullUrl = cleanUrl
            activeBrowserStartMs = nowMs
            activeBrowserIsPdf = isPdf
        }
    }

    fun flushBrowserSession(context: Context) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            if (flushBrowserSessionInternal(dir, nowMs)) {
                writeSummaryInternal(dir, date, nowMs)
            }
        }
    }

    fun getSessionLaunchCounts(context: Context): Map<String, Int> {
        val app = context.applicationContext
        return try {
            val date = LocalDate.now(ZoneId.systemDefault()).toString()
            val file = File(telemetryDir(app), "sessions_$date.jsonl")
            if (!file.exists()) return emptyMap()
            val counts = mutableMapOf<String, Int>()
            file.forEachLine { line ->
                TelemetryAggregator.parseSessionLine(line)?.let { s ->
                    counts[s.pkg] = (counts[s.pkg] ?: 0) + 1
                }
            }
            counts
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun recordScreenEvent(context: Context, screenEvent: String) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            if (screenEvent == "user_present") {
                lastUnlockAtMs = nowMs
            }
            appendEventInternal(
                dir = dir,
                nowMs = nowMs,
                date = date,
                timeStr = timeStr,
                tz = zone.id,
                type = screenEvent,
                source = "l1",
                details = emptyMap()
            )
            if (screenEvent == "screen_off") {
                resolvePendingPostBlockIfDue(dir, zone, nowMs, date, timeStr, "screen_off")
                flushActiveSessionInternal(dir, nowMs)
                reconcileUsageEventsInternal(app, dir, date, nowMs)
                writeSummaryInternal(dir, date, nowMs)
            } else if (screenEvent == "user_present") {
                writeSummaryInternal(dir, date, nowMs)
            }
        }
    }

    fun recordForegroundTransition(
        context: Context,
        packageName: String,
        isEmergencyActive: Boolean,
        justUnlocked: Boolean,
        viaHint: String? = null
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            if (activePkg == packageName) return@execute
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)

            val prevPkg = activePkg ?: lastClosedPkg
            flushActiveSessionInternal(dir, nowMs)

            resolvePendingPostBlockIfDue(dir, zone, nowMs, date, timeStr, packageName)

            val computedVia = when {
                !viaHint.isNullOrBlank() -> viaHint
                lastClickedNotifPkg == packageName && (nowMs - lastClickedNotifAtMs) in 0L..15_000L -> "notification"
                (recentPostedNotifByPkg[packageName] ?: 0L).let { it > 0L && (nowMs - it) in 0L..8_000L } -> "notification"
                prevPkg in LAUNCHER_PACKAGES -> "launcher"
                justUnlocked -> "unlock_resume"
                else -> "switch"
            }
            if (computedVia == "notification" && lastClickedNotifPkg == packageName) {
                lastClickedNotifPkg = null
            }

            activePkg = packageName
            activePkgStartMs = nowMs
            activePkgAfterUnlock = justUnlocked
            activePkgDuringEmergency = isEmergencyActive
            activePkgFrom = prevPkg
            activePkgVia = computedVia
            activeClicks.set(0)
            activeLongClicks.set(0)
            activeScrolls.set(0)
            activeTextEdits.set(0)
        }
    }

    fun endActiveSession(context: Context, shellPkg: String = "") {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            flushActiveSessionInternal(dir, nowMs)
            if (shellPkg.isNotBlank()) {
                lastClosedPkg = shellPkg
            }
        }
    }

    fun flushActiveSession(context: Context) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            if (flushActiveSessionInternal(dir, nowMs)) {
                writeSummaryInternal(dir, date, nowMs)
            }
        }
    }

    fun recordCollectorHeartbeat(context: Context, layer: String) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val hourKey = String.format(Locale.US, "%02d", zdt.hour)
            val minute = zdt.minute
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            val cur = cachedCoverage?.takeIf { it.date == date } ?: CollectorCoverageDay(date = date)
            val nextHours = cur.activeMinutesByHour.toMutableMap()
            val hourSet = (nextHours[hourKey] ?: emptySet()).toMutableSet()
            hourSet.add(minute)
            nextHours[hourKey] = hourSet
            val updated = cur.copy(
                activeMinutesByHour = nextHours,
                l1Heartbeats = cur.l1Heartbeats + if (layer == "l1") 1 else 0,
                l3Heartbeats = cur.l3Heartbeats + if (layer == "l3") 1 else 0
            )
            cachedCoverage = updated
            if (nowMs - lastCoverageWrittenAtMs >= COVERAGE_WRITE_INTERVAL_MS) {
                writeCoverageInternal(dir, updated, nowMs)
            }
        }
    }

    fun recordCollectorState(context: Context, layer: String, up: Boolean, reason: String) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            appendEventInternal(
                dir = dir,
                nowMs = nowMs,
                date = date,
                timeStr = zdt.toLocalTime().format(timeFormatter),
                tz = zone.id,
                type = if (up) "collector_up" else "collector_down",
                source = layer,
                details = mapOf("layer" to layer, "reason" to reason)
            )
            if (!up) {
                val cur = cachedCoverage?.takeIf { it.date == date } ?: CollectorCoverageDay(date = date)
                val nextDown = cur.downReasons.toMutableMap()
                val key = "${layer}_$reason"
                nextDown[key] = (nextDown[key] ?: 0) + 1
                val updated = cur.copy(downReasons = nextDown)
                cachedCoverage = updated
                writeCoverageInternal(dir, updated, nowMs)
            }
            writeSummaryInternal(dir, date, nowMs)
        }
    }

    fun recordNotificationEvent(
        context: Context,
        type: String,
        pkg: String,
        channelId: String,
        category: String,
        title: String = "",
        textPreview: String = "",
        reason: String? = null,
        postedAgeSec: Long? = null
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zone = ZoneId.systemDefault()
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)

            if (type == "notif_posted") {
                recentPostedNotifByPkg[pkg] = nowMs
            } else if (type == "notif_removed" && reason == "clicked") {
                lastClickedNotifPkg = pkg
                lastClickedNotifAtMs = nowMs
            }

            val details = linkedMapOf(
                "pkg" to pkg,
                "channel" to channelId.take(64),
                "category" to category.take(32)
            )
            if (title.isNotEmpty()) details["title"] = title.take(120)
            if (textPreview.isNotEmpty()) details["text"] = textPreview.take(200)
            if (reason != null) details["reason"] = reason
            if (postedAgeSec != null) details["ageSec"] = postedAgeSec.toString()

            appendEventInternal(
                dir = dir,
                nowMs = nowMs,
                date = date,
                timeStr = zdt.toLocalTime().format(timeFormatter),
                tz = zone.id,
                type = type,
                source = "notif",
                details = details
            )
            if (nowMs - lastSummaryWrittenAtMs >= SUMMARY_THROTTLE_MS) {
                writeSummaryInternal(dir, date, nowMs)
            }
        }
    }

    fun recordDeviceContextSnapshot(context: Context, source: String = "l3") {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            try {
                val zone = ZoneId.systemDefault()
                val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
                val date = zdt.toLocalDate().toString()
                val timeStr = zdt.toLocalTime().format(timeFormatter)
                val dir = telemetryDir(app)
                hydrateDayIfNeeded(dir, date)

                val batteryIntent = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
                val batteryPct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
                val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                val charging = plugged != 0
                val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
                val tempC = if (tempTenths > 0) String.format(Locale.US, "%.1f", tempTenths / 10.0) else ""

                val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val powerSave = pm?.isPowerSaveMode == true

                val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val activeNet = cm?.activeNetwork
                val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
                val transport = when {
                    caps == null -> "NONE"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
                    else -> "OTHER"
                }
                val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false

                var ssid = ""
                if (transport == "WIFI") {
                    try {
                        val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                        @Suppress("DEPRECATION")
                        val rawSsid = wm?.connectionInfo?.ssid
                        if (!rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>") {
                            ssid = rawSsid.trim('"').take(64)
                        }
                    } catch (_: Exception) {
                    }
                }

                val brightness = try {
                    Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                } catch (_: Exception) {
                    -1
                }
                val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val dndFilter = nm?.currentInterruptionFilter ?: -1
                val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val ringer = am?.ringerMode ?: -1

                val adb = Settings.Global.getString(app.contentResolver, Settings.Global.ADB_ENABLED) ?: "0"
                val devOpts = Settings.Global.getString(app.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) ?: "0"
                val airplane = Settings.Global.getString(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON) ?: "0"
                val dnsMode = Settings.Global.getString(app.contentResolver, "private_dns_mode") ?: "null"
                val dnsSpec = Settings.Global.getString(app.contentResolver, "private_dns_specifier") ?: "null"

                val details = linkedMapOf(
                    "batteryPct" to batteryPct.toString(),
                    "charging" to charging.toString(),
                    "powerSave" to powerSave.toString(),
                    "transport" to transport,
                    "vpn" to vpn.toString(),
                    "metered" to metered.toString(),
                    "brightness" to brightness.toString(),
                    "dnd" to dndFilter.toString(),
                    "ringer" to ringer.toString(),
                    "adb" to adb,
                    "devOpts" to devOpts,
                    "airplane" to airplane,
                    "dnsMode" to dnsMode,
                    "dnsSpec" to dnsSpec
                )
                if (tempC.isNotEmpty()) details["batteryTempC"] = tempC
                if (ssid.isNotEmpty()) details["ssid"] = ssid

                appendEventInternal(dir, nowMs, date, timeStr, zone.id, "device_context", source, details)

                if (lastAdbState != adb) {
                    val firstTime = lastAdbState == null
                    lastAdbState = adb
                    if (!firstTime || adb == "1") {
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "adb_state", source, mapOf("adb" to adb, "devOpts" to devOpts))
                    }
                }
                val vpnStr = vpn.toString()
                if (lastVpnState != vpnStr) {
                    val firstTime = lastVpnState == null
                    lastVpnState = vpnStr
                    if (!firstTime || vpn) {
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "vpn_state", source, mapOf("vpn" to vpnStr, "transport" to transport))
                    }
                }
                if (lastAirplaneState != airplane) {
                    val firstTime = lastAirplaneState == null
                    lastAirplaneState = airplane
                    if (!firstTime || airplane == "1") {
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "airplane_mode", source, mapOf("airplane" to airplane))
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun runFullHealthSnapshot(context: Context, force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            try {
                val zone = ZoneId.systemDefault()
                val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
                val date = zdt.toLocalDate().toString()
                val timeStr = zdt.toLocalTime().format(timeFormatter)
                val dir = telemetryDir(app)
                hydrateDayIfNeeded(dir, date)

                val dpm = app.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                val adminActive = dpm?.isAdminActive(ComponentName(app.packageName, "${app.packageName}.KuroDeviceAdminReceiver")) == true

                val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                val usageMode = if (appOps != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
                    } else {
                        @Suppress("DEPRECATION")
                        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
                    }
                } else {
                    AppOpsManager.MODE_ERRORED
                }
                val usageAccess = usageMode == AppOpsManager.MODE_ALLOWED

                val enabledNotif = Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners").orEmpty()
                val notifAccess = enabledNotif.contains(app.packageName)

                val enabledA11y = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                val a11yEnabled = enabledA11y.contains(app.packageName)

                val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val batteryWhitelist = pm?.isIgnoringBatteryOptimizations(app.packageName) == true

                val writeSecure = app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

                val signature = "$adminActive|$usageAccess|$notifAccess|$a11yEnabled|$batteryWhitelist|$writeSecure"
                if (force || lastHealthDate != date || lastHealthSignature != signature) {
                    lastHealthDate = date
                    lastHealthSignature = signature
                    appendEventInternal(
                        dir = dir,
                        nowMs = nowMs,
                        date = date,
                        timeStr = timeStr,
                        tz = zone.id,
                        type = "health_snapshot",
                        source = "l3",
                        details = mapOf(
                            "adminActive" to adminActive.toString(),
                            "usageAccess" to usageAccess.toString(),
                            "notifAccess" to notifAccess.toString(),
                            "a11yEnabled" to a11yEnabled.toString(),
                            "batteryWhitelist" to batteryWhitelist.toString(),
                            "writeSecure" to writeSecure.toString()
                        )
                    )
                }

                if (lastAdminActive == true && !adminActive) {
                    appendEventInternal(dir, nowMs, date, timeStr, zone.id, "admin_disabled", "l3", emptyMap())
                }
                lastAdminActive = adminActive

                if (lastUsageAccess == true && !usageAccess) {
                    appendEventInternal(dir, nowMs, date, timeStr, zone.id, "usage_access_revoked", "l3", emptyMap())
                }
                lastUsageAccess = usageAccess

                if (lastNotifAccess == true && !notifAccess) {
                    appendEventInternal(dir, nowMs, date, timeStr, zone.id, "notification_access_revoked", "l3", emptyMap())
                }
                lastNotifAccess = notifAccess
            } catch (_: Exception) {
            }
        }
    }

    fun captureScreenTimeAndSummaryIfDue(context: Context, force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        val prev = lastScreenTimeCaptureMs.get()
        if (!force && nowMs - prev < SCREENTIME_INTERVAL_MS) return
        if (!lastScreenTimeCaptureMs.compareAndSet(prev, nowMs)) return

        val app = context.applicationContext
        writer.execute {
            try {
                val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return@execute
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val date = today.toString()
                val dir = telemetryDir(app)
                hydrateDayIfNeeded(dir, date)

                val startOfDayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
                val stats = usm.queryAndAggregateUsageStats(startOfDayMs, nowMs)

                val aggregated = linkedMapOf<String, Long>()
                for ((pkg, usage) in stats) {
                    val fgMs = usage.totalTimeInForeground
                    if (fgMs > 0L) aggregated[pkg] = fgMs
                }
                if (aggregated.isNotEmpty()) {
                    cachedScreenTime = aggregated
                    writeTextAtomic(
                        File(dir, "screentime_$date.json"),
                        TelemetryAggregator.encodeScreenTimeJson(date, nowMs, aggregated)
                    )
                }
                reconcileUsageEventsInternal(app, dir, date, nowMs)
                writeSummaryInternal(dir, date, nowMs)
            } catch (_: Exception) {
            }
        }
    }

    fun checkSystemIntegrityIfDue(
        context: Context,
        trustedDnsHosts: Set<String> = setOf(
            "adult-filter-dns.cleanbrowsing.org",
            "family.cloudflare-dns.com",
            "family.adguard-dns.com"
        ),
        authorizedDnsFallbackProvider: () -> Boolean = { false }
    ) {
        val nowMs = System.currentTimeMillis()
        val prev = lastIntegrityCheckMs.get()
        if (nowMs - prev < INTEGRITY_INTERVAL_MS) return
        if (!lastIntegrityCheckMs.compareAndSet(prev, nowMs)) return

        val app = context.applicationContext
        writer.execute {
            try {
                val zone = ZoneId.systemDefault()
                val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
                val date = zdt.toLocalDate().toString()
                val timeStr = zdt.toLocalTime().format(timeFormatter)
                val dir = telemetryDir(app)
                hydrateDayIfNeeded(dir, date)

                val mode = Settings.Global.getString(app.contentResolver, "private_dns_mode") ?: "null"
                val spec = Settings.Global.getString(app.contentResolver, "private_dns_specifier") ?: "null"
                val authorizedDnsFallback = authorizedDnsFallbackProvider()
                val dnsHealthy = (mode == "hostname" && spec in trustedDnsHosts) ||
                    (mode == "opportunistic" && authorizedDnsFallback)
                val dnsSnapshot = "$mode:$spec"
                if (!dnsHealthy) {
                    if (lastDnsTamperState != dnsSnapshot) {
                        lastDnsTamperState = dnsSnapshot
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "dns_tamper", "l1", mapOf("mode" to mode, "specifier" to spec))
                    }
                } else {
                    lastDnsTamperState = null
                }

                val browserPkg = resolveDefaultPackage(
                    app,
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                )
                if (browserPkg != null && browserPkg != app.packageName) {
                    if (lastBrowserRoleTamperPkg != browserPkg) {
                        lastBrowserRoleTamperPkg = browserPkg
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "browser_role_changed", "l1", mapOf("pkg" to browserPkg))
                    }
                } else {
                    lastBrowserRoleTamperPkg = null
                }

                val homePkg = resolveDefaultPackage(
                    app,
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                )
                if (homePkg != null && homePkg != EXPECTED_HOME_PACKAGE) {
                    if (lastHomeRoleTamperPkg != homePkg) {
                        lastHomeRoleTamperPkg = homePkg
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "home_role_changed", "l1", mapOf("pkg" to homePkg))
                    }
                } else {
                    lastHomeRoleTamperPkg = null
                }

                val hasSecureSettings = app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
                    PackageManager.PERMISSION_GRANTED
                if (!hasSecureSettings) {
                    if (!lastSecureSettingsRevokedLogged) {
                        lastSecureSettingsRevokedLogged = true
                        appendEventInternal(dir, nowMs, date, timeStr, zone.id, "secure_settings_revoked", "l1", emptyMap())
                    }
                } else {
                    lastSecureSettingsRevokedLogged = false
                }
            } catch (_: Exception) {
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun reconcileUsageEventsInternal(app: Context, dir: File, date: String, nowMs: Long) {
        try {
            val usm = app.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
            val zone = ZoneId.systemDefault()
            val startOfDayMs = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
            val usageEvents = usm.queryEvents(startOfDayMs, nowMs) ?: return

            val activeStarts = mutableMapOf<String, Long>()
            val spans = mutableListOf<UsageSessionSpan>()
            val event = UsageEvents.Event()
            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                val pkg = event.packageName ?: continue
                when (event.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                        activeStarts.putIfAbsent(pkg, event.timeStamp)
                    }
                    UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                        val start = activeStarts.remove(pkg)
                        if (start != null && event.timeStamp > start) {
                            spans.add(UsageSessionSpan(pkg = pkg, startMs = start, endMs = event.timeStamp))
                        }
                    }
                }
            }

            val recovered = TelemetryAggregator.reconcileUsageSessions(
                existingL1 = cachedSessions,
                usageSpans = spans,
                ignoredPackages = DEFAULT_IGNORED_PACKAGES
            )
            if (recovered.isNotEmpty()) {
                val file = File(dir, "sessions_$date.jsonl")
                val sb = StringBuilder()
                recovered.forEach { s ->
                    cachedSessions.add(s)
                    sb.append(TelemetryAggregator.encodeSessionLine(s)).append('\n')
                }
                file.appendText(sb.toString())
            }

            val mismatches = TelemetryAggregator.detectReconcileMismatches(
                l1Sessions = cachedSessions,
                usageSpans = spans,
                ignoredPackages = DEFAULT_IGNORED_PACKAGES
            )
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val hourKey = String.format(Locale.US, "%02d", zdt.hour)
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            var newMismatches = 0
            for ((pkg, pair) in mismatches) {
                if (mismatchLoggedHourByPkg[pkg] != "$date-$hourKey") {
                    mismatchLoggedHourByPkg[pkg] = "$date-$hourKey"
                    newMismatches++
                    appendEventInternal(
                        dir = dir,
                        nowMs = nowMs,
                        date = date,
                        timeStr = timeStr,
                        tz = zone.id,
                        type = "reconcile_mismatch",
                        source = "l2",
                        details = mapOf("pkg" to pkg, "l1Sec" to pair.first.toString(), "l2Sec" to pair.second.toString())
                    )
                }
            }

            val cur = cachedCoverage?.takeIf { it.date == date } ?: CollectorCoverageDay(date = date)
            val updated = cur.copy(
                l2Reconciles = cur.l2Reconciles + 1,
                l2RecoveredSessions = cur.l2RecoveredSessions + recovered.size,
                reconcileMismatches = cur.reconcileMismatches + newMismatches
            )
            cachedCoverage = updated
            writeCoverageInternal(dir, updated, nowMs)
        } catch (_: Exception) {
        }
    }

    private fun resolvePendingPostBlockIfDue(
        dir: File,
        zone: ZoneId,
        nowMs: Long,
        date: String,
        timeStr: String,
        nextPkg: String
    ) {
        val pending = pendingPostBlock ?: return
        val elapsedMs = nowMs - pending.blockedAtMs
        if (elapsedMs > POST_BLOCK_WINDOW_MS) {
            pendingPostBlock = null
            return
        }
        if (nextPkg == pending.target) return
        val delaySec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val bucket = when {
            delaySec <= 5L -> "5s"
            delaySec <= 30L -> "30s"
            else -> "120s"
        }
        pendingPostBlock = null
        appendEventInternal(
            dir = dir,
            nowMs = nowMs,
            date = date,
            timeStr = timeStr,
            tz = zone.id,
            type = "post_block_action",
            source = "l1",
            details = mapOf(
                "target" to pending.target,
                "reason" to pending.reason,
                "nextPkg" to nextPkg,
                "delaySec" to delaySec.toString(),
                "bucket" to bucket
            )
        )
    }

    private fun resolveDefaultPackage(app: Context, intent: Intent): String? {
        return try {
            app.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
        } catch (_: Exception) {
            null
        }
    }

    private fun hydrateDayIfNeeded(dir: File, date: String) {
        if (hydratedDate == date) return
        hydratedDate = date

        cachedEvents = File(dir, "events_$date.jsonl")
            .takeIf { it.exists() }
            ?.readLines()
            ?.mapNotNull(TelemetryAggregator::parseEventLine)
            ?.toMutableList()
            ?: mutableListOf()

        cachedSessions = File(dir, "sessions_$date.jsonl")
            .takeIf { it.exists() }
            ?.readLines()
            ?.mapNotNull(TelemetryAggregator::parseSessionLine)
            ?.toMutableList()
            ?: mutableListOf()

        cachedBrowserVisits = File(dir, "browser_visits_$date.jsonl")
            .takeIf { it.exists() }
            ?.readLines()
            ?.mapNotNull(TelemetryAggregator::parseBrowserVisitLine)
            ?.toMutableList()
            ?: mutableListOf()

        cachedBlockedDay = File(dir, "blocked_attempts_$date.json")
            .takeIf { it.exists() }
            ?.readText()
            ?.let(TelemetryAggregator::parseBlockedAttemptsJson)

        cachedScreenTime = File(dir, "screentime_$date.json")
            .takeIf { it.exists() }
            ?.readText()
            ?.let(TelemetryAggregator::parseScreenTimeJson)
            ?: emptyMap()

        cachedCoverage = File(dir, "coverage_$date.json")
            .takeIf { it.exists() }
            ?.readText()
            ?.let(TelemetryAggregator::parseCoverageJson)

        lastUnlockAtMs = cachedEvents.lastOrNull { it.type == "user_present" }?.ts ?: 0L
    }

    private fun appendEventInternal(
        dir: File,
        nowMs: Long,
        date: String,
        timeStr: String,
        tz: String,
        type: String,
        source: String,
        details: Map<String, String>
    ) {
        try {
            val record = TelemetryEventRecord(
                ts = nowMs,
                date = date,
                time = timeStr,
                type = type,
                detail = details,
                source = source,
                tz = tz,
                schemaVersion = TELEMETRY_SCHEMA_VERSION
            )
            cachedEvents.add(record)
            File(dir, "events_$date.jsonl").appendText(TelemetryAggregator.encodeEventLine(record) + "\n")
        } catch (_: Exception) {
        }
    }

    private fun flushActiveSessionInternal(dir: File, nowMs: Long): Boolean {
        val pkg = activePkg ?: return false
        val start = activePkgStartMs
        val fromPkg = activePkgFrom
        val via = activePkgVia
        val clicks = activeClicks.getAndSet(0)
        val longClicks = activeLongClicks.getAndSet(0)
        val scrolls = activeScrolls.getAndSet(0)
        val textEdits = activeTextEdits.getAndSet(0)
        activePkg = null
        lastClosedPkg = pkg
        if (start <= 0L || nowMs <= start) return false
        val durationSec = ((nowMs - start) / 1000L).coerceAtLeast(0L)
        if (durationSec < 1L) return false

        return try {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val session = TelemetrySessionRecord(
                pkg = pkg,
                startMs = start,
                endMs = nowMs,
                durationSec = durationSec,
                afterUnlock = activePkgAfterUnlock,
                duringEmergency = activePkgDuringEmergency,
                source = "l1",
                fromPkg = fromPkg,
                via = via,
                clicks = clicks,
                scrolls = scrolls,
                longClicks = longClicks,
                textEdits = textEdits,
                schemaVersion = TELEMETRY_SCHEMA_VERSION
            )
            cachedSessions.add(session)
            File(dir, "sessions_$date.jsonl").appendText(TelemetryAggregator.encodeSessionLine(session) + "\n")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun flushBrowserSessionInternal(dir: File, nowMs: Long): Boolean {
        val host = activeBrowserHost ?: return false
        val start = activeBrowserStartMs
        val isPdf = activeBrowserIsPdf
        val path = activeBrowserPath
        val title = activeBrowserTitle
        val ref = activeBrowserReferrer
        val nav = activeBrowserNavType
        val fullUrl = activeBrowserFullUrl
        activeBrowserHost = null
        activeBrowserPath = "/"
        activeBrowserTitle = ""
        activeBrowserReferrer = ""
        activeBrowserNavType = "link"
        activeBrowserFullUrl = ""
        activeBrowserStartMs = 0L
        activeBrowserIsPdf = false
        if (start <= 0L || nowMs <= start) return false
        val durationSec = ((nowMs - start) / 1000L).coerceAtLeast(1L)

        return try {
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            val visit = BrowserVisitRecord(
                host = host,
                startMs = start,
                endMs = nowMs,
                durationSec = durationSec,
                isPdf = isPdf,
                path = path,
                title = title,
                referrerHost = ref,
                navType = nav,
                fullUrl = fullUrl,
                schemaVersion = TELEMETRY_SCHEMA_VERSION
            )
            cachedBrowserVisits.add(visit)
            File(dir, "browser_visits_$date.jsonl").appendText(TelemetryAggregator.encodeBrowserVisitLine(visit) + "\n")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun writeCoverageInternal(dir: File, cov: CollectorCoverageDay, nowMs: Long) {
        writeTextAtomic(File(dir, "coverage_${cov.date}.json"), TelemetryAggregator.encodeCoverageJson(cov))
        lastCoverageWrittenAtMs = nowMs
    }

    private fun writeSummaryInternal(dir: File, date: String, nowMs: Long) {
        try {
            val blocked = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val cov = cachedCoverage?.takeIf { it.date == date }
            if (cov != null) {
                writeCoverageInternal(dir, cov, nowMs)
            }
            val summary = TelemetryAggregator.buildDailySummaryJson(
                date = date,
                updatedAtMs = nowMs,
                screenTimeMs = cachedScreenTime,
                blockedDay = blocked,
                events = cachedEvents,
                sessions = cachedSessions,
                browserVisits = cachedBrowserVisits,
                coverage = cov
            )
            writeTextAtomic(File(dir, "daily_summary_$date.json"), summary)
            lastSummaryWrittenAtMs = nowMs

            // Update monthly index
            val month = date.take(7)
            val indexFile = File(dir, "index_$month.json")
            val existingIndex = if (indexFile.exists()) {
                TelemetryAggregator.parseMonthlyIndexJson(indexFile.readText())
            } else {
                linkedMapOf()
            }
            val realMin = cachedSessions.sumOf { it.durationSec } / 60L
            val sysMin = cachedScreenTime.values.sum() / 60_000L
            val unlocks = cachedEvents.count { it.type == "user_present" }
            val topApp = cachedSessions.groupBy { it.pkg }
                .maxByOrNull { (_, list) -> list.sumOf { it.durationSec } }?.key ?: "none"
            val ritualsDone = cachedEvents.count { it.type == "ritual_precompleted" || it.type == "alarm_dismissed" }
            val parsedSummary = MiniJsonParserCompat.extractDerivedAndCoverage(summary)
            existingIndex[date] = MonthlyIndexDay(
                date = date,
                realActiveMin = realMin,
                totalSystemMin = sysMin,
                unlocks = unlocks,
                blockedEpisodes = blocked.totalEpisodes,
                circumventionScore = parsedSummary.first,
                coveragePct = parsedSummary.second,
                dataQualityScore = parsedSummary.third,
                topApp = topApp,
                ritualsDone = ritualsDone
            )
            writeTextAtomic(indexFile, TelemetryAggregator.encodeMonthlyIndexJson(month, existingIndex))
        } catch (_: Exception) {
        }
    }

    private fun writeTextAtomic(file: File, content: String) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(file)) {
                file.writeText(content)
                tmp.delete()
            }
        } catch (_: Exception) {
            try {
                file.writeText(content)
            } catch (_: Exception) {
            }
        }
    }

    private fun telemetryDir(app: Context): File =
        File(app.filesDir, DIR_NAME).apply { mkdirs() }
}

private object MiniJsonParserCompat {
    fun extractDerivedAndCoverage(summaryJson: String): Triple<Int, Int, Int> {
        val circumvention = Regex(""""circumventionScore":\s*(\d+)""").find(summaryJson)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val coverage = Regex(""""overallPct":\s*(\d+)""").find(summaryJson)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val quality = Regex(""""dataQualityScore":\s*(\d+)""").find(summaryJson)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return Triple(circumvention, coverage, quality)
    }
}
