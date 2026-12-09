package com.kuro.lite.core.telemetry

import android.app.usage.UsageStatsManager
import android.content.Context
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
 * Writes asynchronously on a single background executor to `files/telemetry/` with 30-day retention.
 */
object KuroTelemetry {
    private const val DIR_NAME = "telemetry"
    private const val RETENTION_DAYS = 30L
    private const val SCREENTIME_INTERVAL_MS = 15L * 60L * 1000L
    private const val INTEGRITY_INTERVAL_MS = 5L * 60L * 1000L

    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kuro-telemetry").apply { isDaemon = true }
    }
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val lastScreenTimeCaptureMs = AtomicLong(0L)
    private val lastIntegrityCheckMs = AtomicLong(0L)
    @Volatile private var lastPrunedDate = ""

    // In-memory state owned exclusively by the single-threaded writer executor
    private var cachedBlockedDay: BlockedAttemptsDay? = null
    private var cachedEvents = mutableListOf<TelemetryEventRecord>()
    private var cachedEventsDate = ""
    private var cachedSessions = mutableListOf<TelemetrySessionRecord>()
    private var cachedSessionsDate = ""
    private var cachedScreenTime: Map<String, Long> = emptyMap()
    private var activePkg: String? = null
    private var activePkgStartMs: Long = 0L
    private var activePkgAfterUnlock: Boolean = false
    private var activePkgDuringEmergency: Boolean = false
    private var lastDnsTamperState: String? = null

    fun logEvent(
        context: Context,
        type: String,
        details: Map<String, Any?> = emptyMap()
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        val detailStrings = details.entries.associate { (k, v) -> k to (v?.toString() ?: "null") }
        writer.execute {
            appendEventInternal(app, nowMs, type, detailStrings)
        }
    }

    fun recordBlockedAttempt(
        context: Context,
        target: String,
        reason: String
    ) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)

            appendEventInternal(
                app,
                nowMs,
                "guard_denied",
                mapOf("target" to target, "reason" to reason)
            )

            val prev = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val updated = TelemetryAggregator.recordBlockedAttempt(
                current = prev,
                hour = zdt.hour,
                target = target,
                reason = reason,
                timeStr = timeStr
            )
            cachedBlockedDay = updated
            val dir = telemetryDir(app)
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

    fun recordScreenEvent(context: Context, screenEvent: String) {
        val nowMs = System.currentTimeMillis()
        val app = context.applicationContext
        writer.execute {
            appendEventInternal(app, nowMs, screenEvent, emptyMap())
            if (screenEvent == "screen_off") {
                flushActiveSessionInternal(app, nowMs)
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
            flushActiveSessionInternal(app, nowMs)
            activePkg = packageName
            activePkgStartMs = nowMs
            activePkgAfterUnlock = justUnlocked
            activePkgDuringEmergency = isEmergencyActive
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
                val startOfDayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
                val stats = usm.queryAndAggregateUsageStats(startOfDayMs, nowMs)

                val aggregated = linkedMapOf<String, Long>()
                for ((pkg, usage) in stats) {
                    val fgMs = usage.totalTimeInForeground
                    if (fgMs > 0L) aggregated[pkg] = fgMs
                }
                cachedScreenTime = aggregated
                val dir = telemetryDir(app)
                if (aggregated.isNotEmpty()) {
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
        expectedDns: String = "adult-filter-dns.cleanbrowsing.org"
    ) {
        val nowMs = System.currentTimeMillis()
        val prev = lastIntegrityCheckMs.get()
        if (nowMs - prev < INTEGRITY_INTERVAL_MS) return
        if (!lastIntegrityCheckMs.compareAndSet(prev, nowMs)) return

        val app = context.applicationContext
        writer.execute {
            try {
                val mode = Settings.Global.getString(app.contentResolver, "private_dns_mode") ?: "null"
                val spec = Settings.Global.getString(app.contentResolver, "private_dns_specifier") ?: "null"
                val snapshot = "$mode:$spec"
                if (mode != "hostname" || spec != expectedDns) {
                    if (lastDnsTamperState != snapshot) {
                        lastDnsTamperState = snapshot
                        appendEventInternal(
                            app,
                            nowMs,
                            "dns_tamper",
                            mapOf("mode" to mode, "specifier" to spec)
                        )
                    }
                } else {
                    lastDnsTamperState = null
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun appendEventInternal(
        app: Context,
        nowMs: Long,
        type: String,
        details: Map<String, String>
    ) {
        try {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = zdt.toLocalDate().toString()
            val timeStr = zdt.toLocalTime().format(timeFormatter)
            val record = TelemetryEventRecord(
                ts = nowMs,
                date = date,
                time = timeStr,
                type = type,
                detail = details
            )
            if (cachedEventsDate != date) {
                cachedEventsDate = date
                cachedEvents = mutableListOf()
            }
            cachedEvents.add(record)

            val dir = telemetryDir(app)
            File(dir, "events_$date.jsonl").appendText(TelemetryAggregator.encodeEventLine(record) + "\n")
            pruneOldFilesIfNeeded(dir, zdt.toLocalDate())
        } catch (_: Exception) {
        }
    }

    private fun flushActiveSessionInternal(app: Context, nowMs: Long) {
        val pkg = activePkg ?: return
        val start = activePkgStartMs
        activePkg = null
        if (start <= 0L || nowMs <= start) return
        val durationSec = ((nowMs - start) / 1000L).coerceAtLeast(0L)
        if (durationSec < 1L) return

        try {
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
            if (cachedSessionsDate != date) {
                cachedSessionsDate = date
                cachedSessions = mutableListOf()
            }
            cachedSessions.add(session)
            val dir = telemetryDir(app)
            File(dir, "sessions_$date.jsonl").appendText(TelemetryAggregator.encodeSessionLine(session) + "\n")
        } catch (_: Exception) {
        }
    }

    private fun writeSummaryInternal(dir: File, date: String, nowMs: Long) {
        try {
            val blocked = cachedBlockedDay?.takeIf { it.date == date } ?: BlockedAttemptsDay(date = date)
            val events = if (cachedEventsDate == date) cachedEvents else emptyList()
            val sessions = if (cachedSessionsDate == date) cachedSessions else emptyList()
            val summary = TelemetryAggregator.buildDailySummaryJson(
                date = date,
                updatedAtMs = nowMs,
                screenTimeMs = cachedScreenTime,
                blockedDay = blocked,
                events = events,
                sessions = sessions
            )
            File(dir, "daily_summary_$date.json").writeText(summary)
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
