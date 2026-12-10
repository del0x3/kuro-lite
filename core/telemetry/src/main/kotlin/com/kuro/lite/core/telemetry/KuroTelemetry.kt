package com.kuro.lite.core.telemetry

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * 3x Local On-Device Forensic Telemetry (0% cloud, 0% UI).
 * Hydrates existing daily logs on restart and writes asynchronously to `files/telemetry/` with 30-day retention.
 */
object KuroTelemetry {
    private const val DIR_NAME = "telemetry"
    private const val RETENTION_DAYS = 30L
    private const val SCREENTIME_INTERVAL_MS = 5L * 60L * 1000L
    private const val INTEGRITY_INTERVAL_MS = 3L * 60L * 1000L
    private const val IMPULSE_WINDOW_MS = 60_000L
    private const val IMPULSE_THRESHOLD = 3
    private const val SUMMARY_THROTTLE_MS = 30_000L
    private const val EXPECTED_HOME_PACKAGE = "com.kuro.launcher"

    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kuro-telemetry").apply { isDaemon = true }
    }
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val lastScreenTimeCaptureMs = AtomicLong(0L)
    private val lastIntegrityCheckMs = AtomicLong(0L)
    @Volatile private var lastPrunedDate = ""

    // In-memory state owned exclusively by the single-threaded writer executor
    private var hydratedDate = ""
    private var cachedBlockedDay: BlockedAttemptsDay? = null
    private var cachedEvents = mutableListOf<TelemetryEventRecord>()
    private var cachedSessions = mutableListOf<TelemetrySessionRecord>()
    private var cachedBrowserVisits = mutableListOf<BrowserVisitRecord>()
    private var cachedScreenTime: Map<String, Long> = emptyMap()

    private var activePkg: String? = null
    private var activePkgStartMs: Long = 0L
    private var activePkgAfterUnlock: Boolean = false
    private var activePkgDuringEmergency: Boolean = false

    private var activeBrowserHost: String? = null
    private var activeBrowserStartMs: Long = 0L
    private var activeBrowserIsPdf: Boolean = false

    private var lastUnlockAtMs: Long = 0L
    private var lastSummaryWrittenAtMs: Long = 0L
    private val recentBlockedTimestampsMs = ArrayDeque<Long>()
    private var lastImpulseBurstLoggedAtMs: Long = 0L

    private var lastDnsTamperState: String? = null
    private var lastBrowserRoleTamperPkg: String? = null
    private var lastHomeRoleTamperPkg: String? = null
    private var lastSecureSettingsRevokedLogged: Boolean = false

    fun logEvent(
        context: Context,
        type: String,
        details: Map<String, Any?> = emptyMap()
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        val detailStrings = details.entries.associate { (k, v) -> k to (v?.toString() ?: "null") }
        writer.execute {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            appendEventInternal(dir, zdt.toLocalDate(), nowMs, date, zdt.toLocalTime().format(timeFormatter), type, detailStrings)
            val highPriority = type.startsWith("alarm_") || type.startsWith("night_") || type.startsWith("emergency_")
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
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)

            val secSinceUnlock = if (lastUnlockAtMs > 0L && nowMs >= lastUnlockAtMs) {
                (nowMs - lastUnlockAtMs) / 1000L
            } else {
                -1L
            }

            appendEventInternal(
                dir = dir,
                localDate = zdt.toLocalDate(),
                nowMs = nowMs,
                date = date,
                timeStr = timeStr,
                type = "guard_denied",
                details = mapOf(
                    "target" to target,
                    "reason" to reason,
                    "afterUnlock" to afterUnlock.toString(),
                    "secSinceUnlock" to secSinceUnlock.toString()
                )
            )

            while (recentBlockedTimestampsMs.isNotEmpty() && nowMs - recentBlockedTimestampsMs.first() > IMPULSE_WINDOW_MS) {
                recentBlockedTimestampsMs.removeFirst()
            }
            recentBlockedTimestampsMs.addLast(nowMs)
            if (recentBlockedTimestampsMs.size >= IMPULSE_THRESHOLD && nowMs - lastImpulseBurstLoggedAtMs >= IMPULSE_WINDOW_MS) {
                lastImpulseBurstLoggedAtMs = nowMs
                appendEventInternal(
                    dir = dir,
                    localDate = zdt.toLocalDate(),
                    nowMs = nowMs,
                    date = date,
                    timeStr = timeStr,
                    type = "impulse_burst",
                    details = mapOf(
                        "target" to target,
                        "countIn60s" to recentBlockedTimestampsMs.size.toString(),
                        "secSinceUnlock" to secSinceUnlock.toString()
                    )
                )
            }

            val prev = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val updated = TelemetryAggregator.recordBlockedAttempt(
                current = prev,
                hour = zdt.hour,
                target = target,
                reason = reason,
                timeStr = timeStr
            )
            cachedBlockedDay = updated
            File(dir, "blocked_attempts_$date.json")
                .writeText(TelemetryAggregator.encodeBlockedAttemptsJson(updated))
            writeSummaryInternal(dir, date, nowMs)
        }
    }

    fun recordBrowserBlocked(context: Context, rawUrl: String?, reason: String = "POLICY_BLOCKED") {
        val host = TelemetryAggregator.sanitizeHost(rawUrl)
        logEvent(context, "browser_blocked", mapOf("host" to host, "reason" to reason))
    }

    fun recordDownloadBlocked(context: Context, fileName: String, reason: String) {
        logEvent(context, "download_blocked", mapOf("file" to fileName.take(64), "reason" to reason))
    }

    fun recordBrowserHostTransition(context: Context, rawHostOrUrl: String, isPdf: Boolean = false) {
        val host = if (rawHostOrUrl.contains("://")) {
            TelemetryAggregator.sanitizeHost(rawHostOrUrl)
        } else {
            rawHostOrUrl.trim().lowercase().trimEnd('.').ifBlank { "unknown" }
        }
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            if (activeBrowserHost == host && activeBrowserIsPdf == isPdf) return@execute
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            flushBrowserSessionInternal(dir, nowMs)
            activeBrowserHost = host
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
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            if (screenEvent == "user_present") {
                lastUnlockAtMs = nowMs
            }
            appendEventInternal(
                dir = dir,
                localDate = zdt.toLocalDate(),
                nowMs = nowMs,
                date = date,
                timeStr = zdt.toLocalTime().format(timeFormatter),
                type = screenEvent,
                details = emptyMap()
            )
            if (screenEvent == "screen_off") {
                flushActiveSessionInternal(dir, nowMs)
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
        justUnlocked: Boolean
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            if (activePkg == packageName) return@execute
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val dir = telemetryDir(app)
            hydrateDayIfNeeded(dir, date)
            flushActiveSessionInternal(dir, nowMs)
            activePkg = packageName
            activePkgStartMs = nowMs
            activePkgAfterUnlock = justUnlocked
            activePkgDuringEmergency = isEmergencyActive
        }
    }

    fun endActiveSession(context: Context) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val dir = telemetryDir(app)
            val date = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            hydrateDayIfNeeded(dir, date)
            flushActiveSessionInternal(dir, nowMs)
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
                    File(dir, "screentime_$date.json")
                        .writeText(TelemetryAggregator.encodeScreenTimeJson(date, nowMs, aggregated))
                }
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
                val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
                val date = zdt.toLocalDate().toString()
                val timeStr = zdt.toLocalTime().format(timeFormatter)
                val dir = telemetryDir(app)
                hydrateDayIfNeeded(dir, date)

                // 1. Private DNS check (allows authorized opportunistic fallback during captive portals)
                val mode = Settings.Global.getString(app.contentResolver, "private_dns_mode") ?: "null"
                val spec = Settings.Global.getString(app.contentResolver, "private_dns_specifier") ?: "null"
                val authorizedDnsFallback = authorizedDnsFallbackProvider()
                val dnsHealthy = (mode == "hostname" && spec in trustedDnsHosts) ||
                    (mode == "opportunistic" && authorizedDnsFallback)
                val dnsSnapshot = "$mode:$spec"
                if (!dnsHealthy) {
                    if (lastDnsTamperState != dnsSnapshot) {
                        lastDnsTamperState = dnsSnapshot
                        appendEventInternal(dir, zdt.toLocalDate(), nowMs, date, timeStr, "dns_tamper", mapOf("mode" to mode, "specifier" to spec))
                    }
                } else {
                    lastDnsTamperState = null
                }

                // 2. Default Browser role check
                val browserPkg = resolveDefaultPackage(
                    app,
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                )
                if (browserPkg != null && browserPkg != app.packageName) {
                    if (lastBrowserRoleTamperPkg != browserPkg) {
                        lastBrowserRoleTamperPkg = browserPkg
                        appendEventInternal(dir, zdt.toLocalDate(), nowMs, date, timeStr, "browser_role_changed", mapOf("pkg" to browserPkg))
                    }
                } else {
                    lastBrowserRoleTamperPkg = null
                }

                // 3. Default Home role check
                val homePkg = resolveDefaultPackage(
                    app,
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                )
                if (homePkg != null && homePkg != EXPECTED_HOME_PACKAGE) {
                    if (lastHomeRoleTamperPkg != homePkg) {
                        lastHomeRoleTamperPkg = homePkg
                        appendEventInternal(dir, zdt.toLocalDate(), nowMs, date, timeStr, "home_role_changed", mapOf("pkg" to homePkg))
                    }
                } else {
                    lastHomeRoleTamperPkg = null
                }

                // 4. WRITE_SECURE_SETTINGS check
                val hasSecureSettings = app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
                    PackageManager.PERMISSION_GRANTED
                if (!hasSecureSettings) {
                    if (!lastSecureSettingsRevokedLogged) {
                        lastSecureSettingsRevokedLogged = true
                        appendEventInternal(dir, zdt.toLocalDate(), nowMs, date, timeStr, "secure_settings_revoked", emptyMap())
                    }
                } else {
                    lastSecureSettingsRevokedLogged = false
                }
            } catch (_: Exception) {
            }
        }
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

        lastUnlockAtMs = cachedEvents.lastOrNull { it.type == "user_present" }?.ts ?: 0L
    }

    private fun appendEventInternal(
        dir: File,
        localDate: LocalDate,
        nowMs: Long,
        date: String,
        timeStr: String,
        type: String,
        details: Map<String, String>
    ) {
        try {
            val record = TelemetryEventRecord(
                ts = nowMs,
                date = date,
                time = timeStr,
                type = type,
                detail = details
            )
            cachedEvents.add(record)
            File(dir, "events_$date.jsonl").appendText(TelemetryAggregator.encodeEventLine(record) + "\n")
            pruneOldFilesIfNeeded(dir, localDate)
        } catch (_: Exception) {
        }
    }

    private fun flushActiveSessionInternal(dir: File, nowMs: Long): Boolean {
        val pkg = activePkg ?: return false
        val start = activePkgStartMs
        activePkg = null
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
                duringEmergency = activePkgDuringEmergency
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
        activeBrowserHost = null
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
                isPdf = isPdf
            )
            cachedBrowserVisits.add(visit)
            File(dir, "browser_visits_$date.jsonl").appendText(TelemetryAggregator.encodeBrowserVisitLine(visit) + "\n")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun writeSummaryInternal(dir: File, date: String, nowMs: Long) {
        try {
            val blocked = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val summary = TelemetryAggregator.buildDailySummaryJson(
                date = date,
                updatedAtMs = nowMs,
                screenTimeMs = cachedScreenTime,
                blockedDay = blocked,
                events = cachedEvents,
                sessions = cachedSessions,
                browserVisits = cachedBrowserVisits
            )
            File(dir, "daily_summary_$date.json").writeText(summary)
            lastSummaryWrittenAtMs = nowMs
        } catch (_: Exception) {
        }
    }

    private fun telemetryDir(app: Context): File =
        File(app.filesDir, DIR_NAME).apply { mkdirs() }

    private fun pruneOldFilesIfNeeded(dir: File, today: LocalDate) {
        val todayStr = today.toString()
        if (todayStr == lastPrunedDate) return
        lastPrunedDate = todayStr
        val cutoff = today.minusDays(RETENTION_DAYS).toString()
        val dateRegex = Regex("""(\d{4}-\d{2}-\d{2})""")
        dir.listFiles()?.forEach { file ->
            val match = dateRegex.find(file.name)?.groupValues?.getOrNull(1)
            if (match != null && match < cutoff) {
                file.delete()
            }
        }
    }
}
