package com.kuro.lite.core.telemetry

import java.net.URI
import java.util.Locale

/**
 * Pure Kotlin forensic aggregator and JSON/JSONL serializer (zero Android framework stubs).
 */
object TelemetryAggregator {

    fun sanitizeHost(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return "unknown"
        return try {
            val uri = URI(trimmed)
            uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: "unknown"
        } catch (_: Exception) {
            val noScheme = trimmed.substringAfter("://", trimmed)
            val authority = noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            authority.substringAfterLast('@').substringBefore(':').lowercase(Locale.ROOT)
                .takeIf { it.isNotBlank() } ?: "unknown"
        }
    }

    fun recordBlockedAttempt(
        current: BlockedAttemptsDay,
        hour: Int,
        target: String,
        reason: String,
        timeStr: String
    ): BlockedAttemptsDay {
        val hourKey = String.format(Locale.US, "%02d", hour.coerceIn(0, 23))
        val nextByHour = current.byHour.toMutableMap()
        nextByHour[hourKey] = (nextByHour[hourKey] ?: 0) + 1

        val nextByTarget = current.byTarget.toMutableMap()
        val prevTarget = nextByTarget[target]
        nextByTarget[target] = if (prevTarget == null) {
            BlockedTargetStats(count = 1, lastReason = reason, times = listOf(timeStr))
        } else {
            prevTarget.copy(
                count = prevTarget.count + 1,
                lastReason = reason,
                times = prevTarget.times + timeStr
            )
        }

        return current.copy(
            totalAttempts = current.totalAttempts + 1,
            byHour = nextByHour,
            byTarget = nextByTarget
        )
    }

    fun encodeBlockedAttemptsJson(day: BlockedAttemptsDay): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"date\": ").append(q(day.date)).append(",\n")
        sb.append("  \"totalAttempts\": ").append(day.totalAttempts).append(",\n")

        sb.append("  \"byHour\": {")
        val hours = day.byHour.entries.sortedBy { it.key }
        if (hours.isNotEmpty()) {
            sb.append("\n")
            hours.forEachIndexed { idx, (h, c) ->
                sb.append("    ").append(q(h)).append(": ").append(c)
                if (idx < hours.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("},\n")

        sb.append("  \"byTarget\": {")
        val targets = day.byTarget.entries.sortedByDescending { it.value.count }
        if (targets.isNotEmpty()) {
            sb.append("\n")
            targets.forEachIndexed { idx, (target, stats) ->
                sb.append("    ").append(q(target)).append(": {\n")
                sb.append("      \"count\": ").append(stats.count).append(",\n")
                sb.append("      \"lastReason\": ").append(q(stats.lastReason)).append(",\n")
                sb.append("      \"times\": [")
                stats.times.forEachIndexed { tIdx, t ->
                    if (tIdx > 0) sb.append(", ")
                    sb.append(q(t))
                }
                sb.append("]\n")
                sb.append("    }")
                if (idx < targets.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("}\n}")
        return sb.toString()
    }

    fun encodeEventLine(event: TelemetryEventRecord): String {
        val sb = StringBuilder()
        sb.append("{\"ts\":").append(event.ts)
        sb.append(",\"date\":").append(q(event.date))
        sb.append(",\"time\":").append(q(event.time))
        sb.append(",\"type\":").append(q(event.type))
        if (event.detail.isNotEmpty()) {
            sb.append(",\"detail\":{")
            event.detail.entries.forEachIndexed { idx, (k, v) ->
                if (idx > 0) sb.append(',')
                sb.append(q(k)).append(':').append(q(v))
            }
            sb.append('}')
        }
        sb.append('}')
        return sb.toString()
    }

    fun encodeSessionLine(session: TelemetrySessionRecord): String {
        return "{\"pkg\":${q(session.pkg)}," +
            "\"startMs\":${session.startMs}," +
            "\"endMs\":${session.endMs}," +
            "\"durationSec\":${session.durationSec}," +
            "\"afterUnlock\":${session.afterUnlock}," +
            "\"duringEmergency\":${session.duringEmergency}}"
    }

    fun encodeScreenTimeJson(date: String, updatedAtMs: Long, appsMs: Map<String, Long>): String {
        val sorted = appsMs.entries.filter { it.value > 0L }.sortedByDescending { it.value }
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"date\": ").append(q(date)).append(",\n")
        sb.append("  \"updatedAt\": ").append(updatedAtMs).append(",\n")
        sb.append("  \"appsMs\": {")
        if (sorted.isNotEmpty()) {
            sb.append("\n")
            sorted.forEachIndexed { idx, (pkg, ms) ->
                sb.append("    ").append(q(pkg)).append(": ").append(ms)
                if (idx < sorted.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("}\n}")
        return sb.toString()
    }

    fun buildDailySummaryJson(
        date: String,
        updatedAtMs: Long,
        screenTimeMs: Map<String, Long>,
        blockedDay: BlockedAttemptsDay,
        events: List<TelemetryEventRecord>,
        sessions: List<TelemetrySessionRecord>
    ): String {
        val totalScreenMin = screenTimeMs.values.sum() / 60_000L
        val topApps = screenTimeMs.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(10)

        val unlockCount = events.count { it.type == "user_present" }
        val firstApps = mutableMapOf<String, Int>()
        sessions.filter { it.afterUnlock }.forEach { s ->
            firstApps[s.pkg] = (firstApps[s.pkg] ?: 0) + 1
        }

        val alarmStarts = events.count { it.type == "alarm_ring_start" }
        val alarmDismisses = events.filter { it.type == "alarm_dismissed" }
        val alarmWrongScans = events.count { it.type in setOf("alarm_wrong_barcode", "alarm_duplicate_barcode", "alarm_math_wrong") }
        val alarmRebootResumes = events.count { it.type == "alarm_reboot_resumed" }

        val emergencyCount = events.count { it.type == "emergency_activated" }
        val emergencyApps = sessions.filter { it.duringEmergency }.map { it.pkg }.distinct().sorted()

        val nightActivations = events.count { it.type == "night_activated" }
        val nightOverrides = events.count { it.type == "night_temp_brightness_override" }
        val nightTampers = events.count { it.type == "night_manual_tamper" }

        val tamperEvents = events.filter {
            it.type in setOf(
                "clock_tamper",
                "dns_tamper",
                "accessibility_disconnected",
                "removal_requested",
                "download_blocked",
                "night_manual_tamper"
            )
        }

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"date\": ").append(q(date)).append(",\n")
        sb.append("  \"updatedAt\": ").append(updatedAtMs).append(",\n")
        sb.append("  \"totalScreenTimeMin\": ").append(totalScreenMin).append(",\n")
        sb.append("  \"unlockCount\": ").append(unlockCount).append(",\n")
        sb.append("  \"blockedAttemptsTotal\": ").append(blockedDay.totalAttempts).append(",\n")

        sb.append("  \"topAppsMin\": {")
        if (topApps.isNotEmpty()) {
            sb.append("\n")
            topApps.forEachIndexed { idx, (pkg, ms) ->
                sb.append("    ").append(q(pkg)).append(": ").append(ms / 60_000L)
                if (idx < topApps.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("},\n")

        sb.append("  \"firstAppsAfterUnlock\": {")
        val sortedFirst = firstApps.entries.sortedByDescending { it.value }.take(8)
        if (sortedFirst.isNotEmpty()) {
            sb.append("\n")
            sortedFirst.forEachIndexed { idx, (pkg, c) ->
                sb.append("    ").append(q(pkg)).append(": ").append(c)
                if (idx < sortedFirst.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("},\n")

        sb.append("  \"alarms\": {\n")
        sb.append("    \"rings\": ").append(alarmStarts).append(",\n")
        sb.append("    \"dismissals\": ").append(alarmDismisses.size).append(",\n")
        sb.append("    \"wrongAttempts\": ").append(alarmWrongScans).append(",\n")
        sb.append("    \"rebootResumes\": ").append(alarmRebootResumes).append(",\n")
        sb.append("    \"methods\": [")
        alarmDismisses.forEachIndexed { idx, ev ->
            if (idx > 0) sb.append(", ")
            val m = ev.detail["method"] ?: "unknown"
            val dur = ev.detail["ringDurationSec"] ?: "?"
            sb.append(q("$m:${dur}s"))
        }
        sb.append("]\n  },\n")

        sb.append("  \"emergency\": {\n")
        sb.append("    \"activations\": ").append(emergencyCount).append(",\n")
        sb.append("    \"appsOpenedDuringEmergency\": [")
        emergencyApps.forEachIndexed { idx, pkg ->
            if (idx > 0) sb.append(", ")
            sb.append(q(pkg))
        }
        sb.append("]\n  },\n")

        sb.append("  \"night\": {\n")
        sb.append("    \"activations\": ").append(nightActivations).append(",\n")
        sb.append("    \"tempBrightnessOverrides\": ").append(nightOverrides).append(",\n")
        sb.append("    \"manualTampers\": ").append(nightTampers).append("\n")
        sb.append("  },\n")

        sb.append("  \"tamperCount\": ").append(tamperEvents.size).append("\n")
        sb.append("}")
        return sb.toString()
    }

    private fun q(value: String): String {
        val escaped = buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }
        return escaped
    }
}
