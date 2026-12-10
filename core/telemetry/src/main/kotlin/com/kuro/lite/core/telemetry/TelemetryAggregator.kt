package com.kuro.lite.core.telemetry

import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Pure Kotlin forensic aggregator, JSON/JSONL serializer, and disk-hydration parser
 * (zero Android framework stubs so JVM unit tests run without mocking).
 */
object TelemetryAggregator {

    private val nightHours = setOf("21", "22", "23", "00", "01", "02", "03", "04", "05", "06", "07")
    private val tamperEventTypes = setOf(
        "clock_tamper",
        "dns_tamper",
        "accessibility_disconnected",
        "removal_requested",
        "download_blocked",
        "night_manual_tamper",
        "browser_role_changed",
        "home_role_changed",
        "secure_settings_revoked",
        "package_installed",
        "package_removed"
    )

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

    fun encodeBrowserVisitLine(visit: BrowserVisitRecord): String {
        return "{\"host\":${q(visit.host)}," +
            "\"startMs\":${visit.startMs}," +
            "\"endMs\":${visit.endMs}," +
            "\"durationSec\":${visit.durationSec}," +
            "\"isPdf\":${visit.isPdf}}"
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

    fun parseEventLine(line: String): TelemetryEventRecord? {
        val map = MiniJsonParser.parseObject(line) ?: return null
        val ts = (map["ts"] as? Number)?.toLong() ?: return null
        val date = map["date"] as? String ?: return null
        val time = map["time"] as? String ?: return null
        val type = map["type"] as? String ?: return null
        @Suppress("UNCHECKED_CAST")
        val rawDetail = map["detail"] as? Map<String, Any?> ?: emptyMap()
        val detail = rawDetail.entries.associate { (k, v) -> k to (v?.toString() ?: "") }
        return TelemetryEventRecord(ts = ts, date = date, time = time, type = type, detail = detail)
    }

    fun parseSessionLine(line: String): TelemetrySessionRecord? {
        val map = MiniJsonParser.parseObject(line) ?: return null
        val pkg = map["pkg"] as? String ?: return null
        val startMs = (map["startMs"] as? Number)?.toLong() ?: return null
        val endMs = (map["endMs"] as? Number)?.toLong() ?: return null
        val durationSec = (map["durationSec"] as? Number)?.toLong() ?: return null
        val afterUnlock = map["afterUnlock"] as? Boolean ?: false
        val duringEmergency = map["duringEmergency"] as? Boolean ?: false
        return TelemetrySessionRecord(
            pkg = pkg,
            startMs = startMs,
            endMs = endMs,
            durationSec = durationSec,
            afterUnlock = afterUnlock,
            duringEmergency = duringEmergency
        )
    }

    fun parseBrowserVisitLine(line: String): BrowserVisitRecord? {
        val map = MiniJsonParser.parseObject(line) ?: return null
        val host = map["host"] as? String ?: return null
        val startMs = (map["startMs"] as? Number)?.toLong() ?: return null
        val endMs = (map["endMs"] as? Number)?.toLong() ?: return null
        val durationSec = (map["durationSec"] as? Number)?.toLong() ?: return null
        val isPdf = map["isPdf"] as? Boolean ?: false
        return BrowserVisitRecord(
            host = host,
            startMs = startMs,
            endMs = endMs,
            durationSec = durationSec,
            isPdf = isPdf
        )
    }

    fun parseBlockedAttemptsJson(json: String): BlockedAttemptsDay? {
        val map = MiniJsonParser.parseObject(json) ?: return null
        val date = map["date"] as? String ?: return null
        val totalAttempts = (map["totalAttempts"] as? Number)?.toInt() ?: 0

        @Suppress("UNCHECKED_CAST")
        val rawByHour = map["byHour"] as? Map<String, Any?> ?: emptyMap()
        val byHour = rawByHour.entries.mapNotNull { (k, v) ->
            (v as? Number)?.toInt()?.let { k to it }
        }.toMap()

        @Suppress("UNCHECKED_CAST")
        val rawByTarget = map["byTarget"] as? Map<String, Any?> ?: emptyMap()
        val byTarget = buildMap {
            for ((target, rawObj) in rawByTarget) {
                @Suppress("UNCHECKED_CAST")
                val targetMap = rawObj as? Map<String, Any?> ?: continue
                val count = (targetMap["count"] as? Number)?.toInt() ?: continue
                val lastReason = targetMap["lastReason"] as? String ?: ""
                @Suppress("UNCHECKED_CAST")
                val times = (targetMap["times"] as? List<Any?>).orEmpty().mapNotNull { it as? String }
                put(target, BlockedTargetStats(count = count, lastReason = lastReason, times = times))
            }
        }
        return BlockedAttemptsDay(date = date, totalAttempts = totalAttempts, byHour = byHour, byTarget = byTarget)
    }

    fun parseScreenTimeJson(json: String): Map<String, Long> {
        val map = MiniJsonParser.parseObject(json) ?: return emptyMap()
        @Suppress("UNCHECKED_CAST")
        val appsMs = map["appsMs"] as? Map<String, Any?> ?: return emptyMap()
        return appsMs.entries.mapNotNull { (pkg, raw) ->
            (raw as? Number)?.toLong()?.takeIf { it > 0L }?.let { pkg to it }
        }.toMap()
    }

    fun buildDailySummaryJson(
        date: String,
        updatedAtMs: Long,
        screenTimeMs: Map<String, Long>,
        blockedDay: BlockedAttemptsDay,
        events: List<TelemetryEventRecord>,
        sessions: List<TelemetrySessionRecord>,
        browserVisits: List<BrowserVisitRecord> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val totalScreenMin = screenTimeMs.values.sum() / 60_000L
        val realActiveScreenTimeMin = sessions.sumOf { it.durationSec } / 60L
        val topApps = screenTimeMs.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(10)

        val unlockEvents = events.filter { it.type == "user_present" }
        val unlockCount = unlockEvents.size
        val unlocksByHour = mutableMapOf<String, Int>()
        unlockEvents.forEach { ev ->
            val hour = ev.time.take(2)
            if (hour.length == 2) unlocksByHour[hour] = (unlocksByHour[hour] ?: 0) + 1
        }

        val impulseBursts = events.count { it.type == "impulse_burst" }

        val firstApps = mutableMapOf<String, Int>()
        sessions.filter { it.afterUnlock }.forEach { s ->
            firstApps[s.pkg] = (firstApps[s.pkg] ?: 0) + 1
        }

        val shortUnder15s = sessions.count { it.durationSec < 15L }
        val totalSessionSec = sessions.sumOf { it.durationSec }
        val avgSessionSec = if (sessions.isNotEmpty()) totalSessionSec / sessions.size else 0L
        val longestSession = sessions.maxByOrNull { it.durationSec }
        var appSwitches = 0
        for (i in 1 until sessions.size) {
            if (sessions[i].pkg != sessions[i - 1].pkg) appSwitches++
        }

        val activeSecByHour = mutableMapOf<String, Long>()
        val nightAppsSec = mutableMapOf<String, Long>()
        var nightActiveSec = 0L
        sessions.forEach { s ->
            val zdt = Instant.ofEpochMilli(s.startMs).atZone(zoneId)
            val h = String.format(Locale.US, "%02d", zdt.hour)
            activeSecByHour[h] = (activeSecByHour[h] ?: 0L) + s.durationSec
            if (h in nightHours) {
                nightActiveSec += s.durationSec
                nightAppsSec[s.pkg] = (nightAppsSec[s.pkg] ?: 0L) + s.durationSec
            }
        }
        val activeMinutesByHour = activeSecByHour.mapValues { (_, sec) -> sec / 60L }

        val alarmStarts = events.count { it.type == "alarm_ring_start" }
        val alarmDismisses = events.filter { it.type == "alarm_dismissed" }
        val alarmWrongScans = events.count {
            it.type in setOf("alarm_wrong_barcode", "alarm_duplicate_barcode", "alarm_math_wrong")
        }
        val alarmRebootResumes = events.count { it.type == "alarm_reboot_resumed" }
        val alarmPreCompletions = events.count { it.type == "ritual_precompleted" }

        val emergencyCount = events.count { it.type == "emergency_activated" }
        val emergencyApps = sessions.filter { it.duringEmergency }.map { it.pkg }.distinct().sorted()

        val nightActivations = events.count { it.type == "night_activated" }
        val nightRestores = events.count { it.type == "night_restored" || it.type == "night_owner_reset" }
        val nightOverrides = events.count { it.type == "night_temp_brightness_override" }
        val nightTampers = events.count { it.type == "night_manual_tamper" }
        val nightUnlocks = unlocksByHour.entries.filter { it.key in nightHours }.sumOf { it.value }
        val nightBlockedAttempts = blockedDay.byHour.entries.filter { it.key in nightHours }.sumOf { it.value }

        val tamperBreakdown = linkedMapOf<String, Int>()
        events.forEach { ev ->
            val key = when {
                ev.type in tamperEventTypes -> ev.type
                ev.type == "guard_denied" && ev.detail["reason"] == "SELF_PROTECTION" -> "self_protection_denied"
                else -> null
            }
            if (key != null) {
                tamperBreakdown[key] = (tamperBreakdown[key] ?: 0) + 1
            }
        }
        val tamperCount = tamperBreakdown.values.sum()

        val browserTotalSec = browserVisits.sumOf { it.durationSec }
        val browserTopSites = mutableMapOf<String, Long>()
        browserVisits.forEach { v ->
            browserTopSites[v.host] = (browserTopSites[v.host] ?: 0L) + v.durationSec
        }
        val browserBlockedCount = events.count { it.type == "browser_blocked" }
        val browserPdfCount = events.count { it.type == "browser_pdf_opened" } + browserVisits.count { it.isPdf }

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"date\": ").append(q(date)).append(",\n")
        sb.append("  \"updatedAt\": ").append(updatedAtMs).append(",\n")
        sb.append("  \"totalScreenTimeMin\": ").append(totalScreenMin).append(",\n")
        sb.append("  \"realActiveScreenTimeMin\": ").append(realActiveScreenTimeMin).append(",\n")
        sb.append("  \"unlockCount\": ").append(unlockCount).append(",\n")
        appendIntMap(sb, "unlocksByHour", unlocksByHour.toSortedMap(), trailingComma = true)
        sb.append("  \"blockedAttemptsTotal\": ").append(blockedDay.totalAttempts).append(",\n")
        appendIntMap(sb, "blockedByHour", blockedDay.byHour.toSortedMap(), trailingComma = true)
        sb.append("  \"impulseBursts\": ").append(impulseBursts).append(",\n")

        sb.append("  \"sessionsStats\": {\n")
        sb.append("    \"totalSessions\": ").append(sessions.size).append(",\n")
        sb.append("    \"shortUnder15s\": ").append(shortUnder15s).append(",\n")
        sb.append("    \"appSwitches\": ").append(appSwitches).append(",\n")
        sb.append("    \"avgSessionSec\": ").append(avgSessionSec).append(",\n")
        sb.append("    \"longestSessionPkg\": ").append(q(longestSession?.pkg ?: "none")).append(",\n")
        sb.append("    \"longestSessionSec\": ").append(longestSession?.durationSec ?: 0L).append("\n")
        sb.append("  },\n")

        appendLongMap(sb, "activeMinutesByHour", activeMinutesByHour.toSortedMap(), trailingComma = true)
        appendLongMap(sb, "topAppsMin", topApps.associate { it.key to (it.value / 60_000L) }, trailingComma = true)
        appendIntMap(
            sb,
            "firstAppsAfterUnlock",
            firstApps.entries.sortedByDescending { it.value }.take(8).associate { it.toPair() },
            trailingComma = true
        )

        sb.append("  \"alarms\": {\n")
        sb.append("    \"rings\": ").append(alarmStarts).append(",\n")
        sb.append("    \"dismissals\": ").append(alarmDismisses.size).append(",\n")
        sb.append("    \"preCompletions\": ").append(alarmPreCompletions).append(",\n")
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
        sb.append("    \"restores\": ").append(nightRestores).append(",\n")
        sb.append("    \"tempBrightnessOverrides\": ").append(nightOverrides).append(",\n")
        sb.append("    \"manualTampers\": ").append(nightTampers).append(",\n")
        sb.append("    \"unlocks\": ").append(nightUnlocks).append(",\n")
        sb.append("    \"blockedAttempts\": ").append(nightBlockedAttempts).append(",\n")
        sb.append("    \"activeSec\": ").append(nightActiveSec).append(",\n")
        appendLongMap(
            sb,
            "topAppsSec",
            nightAppsSec.entries.sortedByDescending { it.value }.take(5).associate { it.toPair() },
            trailingComma = false,
            indent = "    "
        )
        sb.append("  },\n")

        sb.append("  \"browserStats\": {\n")
        sb.append("    \"totalSiteTimeSec\": ").append(browserTotalSec).append(",\n")
        sb.append("    \"totalVisits\": ").append(browserVisits.size).append(",\n")
        sb.append("    \"uniqueHosts\": ").append(browserTopSites.size).append(",\n")
        sb.append("    \"blockedRequests\": ").append(browserBlockedCount).append(",\n")
        sb.append("    \"pdfOpens\": ").append(browserPdfCount).append(",\n")
        appendLongMap(
            sb,
            "topSitesSec",
            browserTopSites.entries.sortedByDescending { it.value }.take(12).associate { it.toPair() },
            trailingComma = false,
            indent = "    "
        )
        sb.append("  },\n")

        sb.append("  \"tamperCount\": ").append(tamperCount).append(",\n")
        appendIntMap(sb, "tamperBreakdown", tamperBreakdown, trailingComma = false)
        sb.append("}")
        return sb.toString()
    }

    private fun appendIntMap(
        sb: StringBuilder,
        key: String,
        entries: Map<String, Int>,
        trailingComma: Boolean,
        indent: String = "  "
    ) {
        sb.append(indent).append(q(key)).append(": {")
        if (entries.isNotEmpty()) {
            sb.append("\n")
            val list = entries.entries.toList()
            list.forEachIndexed { idx, (k, v) ->
                sb.append(indent).append("  ").append(q(k)).append(": ").append(v)
                if (idx < list.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append(indent)
        }
        sb.append("}")
        if (trailingComma) sb.append(",")
        sb.append("\n")
    }

    private fun appendLongMap(
        sb: StringBuilder,
        key: String,
        entries: Map<String, Long>,
        trailingComma: Boolean,
        indent: String = "  "
    ) {
        sb.append(indent).append(q(key)).append(": {")
        if (entries.isNotEmpty()) {
            sb.append("\n")
            val list = entries.entries.toList()
            list.forEachIndexed { idx, (k, v) ->
                sb.append(indent).append("  ").append(q(k)).append(": ").append(v)
                if (idx < list.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append(indent)
        }
        sb.append("}")
        if (trailingComma) sb.append(",")
        sb.append("\n")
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

private class MiniJsonParser(private val src: String) {
    private var idx = 0

    private fun skipWs() {
        while (idx < src.length && src[idx].isWhitespace()) idx++
    }

    fun readValue(): Any? {
        skipWs()
        if (idx >= src.length) return null
        return when (src[idx]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> if (src.startsWith("true", idx)) { idx += 4; true } else null
            'f' -> if (src.startsWith("false", idx)) { idx += 5; false } else null
            'n' -> if (src.startsWith("null", idx)) { idx += 4; null } else null
            '-', in '0'..'9' -> readNumber()
            else -> null
        }
    }

    fun readObject(): Map<String, Any?>? {
        skipWs()
        if (idx >= src.length || src[idx] != '{') return null
        idx++
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (idx < src.length && src[idx] == '}') {
            idx++
            return map
        }
        while (idx < src.length) {
            skipWs()
            if (idx >= src.length || src[idx] != '"') return null
            val key = readString() ?: return null
            skipWs()
            if (idx >= src.length || src[idx] != ':') return null
            idx++
            val value = readValue()
            map[key] = value
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == '}') {
                idx++
                return map
            } else {
                return null
            }
        }
        return null
    }

    private fun readArray(): List<Any?>? {
        idx++
        val list = ArrayList<Any?>()
        skipWs()
        if (idx < src.length && src[idx] == ']') {
            idx++
            return list
        }
        while (idx < src.length) {
            list.add(readValue())
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == ']') {
                idx++
                return list
            } else {
                return null
            }
        }
        return null
    }

    private fun readString(): String? {
        if (idx >= src.length || src[idx] != '"') return null
        idx++
        val sb = StringBuilder()
        while (idx < src.length) {
            val ch = src[idx++]
            if (ch == '"') return sb.toString()
            if (ch == '\\') {
                if (idx >= src.length) return null
                when (val esc = src[idx++]) {
                    '"', '\\', '/' -> sb.append(esc)
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (idx + 4 > src.length) return null
                        val hex = src.substring(idx, idx + 4).toIntOrNull(16) ?: return null
                        sb.append(hex.toChar())
                        idx += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return null
    }

    private fun readNumber(): Number? {
        val start = idx
        if (src[idx] == '-') idx++
        while (idx < src.length && src[idx].isDigit()) idx++
        var isFloat = false
        if (idx < src.length && src[idx] == '.') {
            isFloat = true
            idx++
            while (idx < src.length && src[idx].isDigit()) idx++
        }
        if (idx < src.length && (src[idx] == 'e' || src[idx] == 'E')) {
            isFloat = true
            idx++
            if (idx < src.length && (src[idx] == '+' || src[idx] == '-')) idx++
            while (idx < src.length && src[idx].isDigit()) idx++
        }
        val token = src.substring(start, idx)
        return if (isFloat) token.toDoubleOrNull() else token.toLongOrNull()
    }

    companion object {
        fun parseObject(text: String): Map<String, Any?>? = runCatching {
            MiniJsonParser(text).readObject()
        }.getOrNull()
    }
}
