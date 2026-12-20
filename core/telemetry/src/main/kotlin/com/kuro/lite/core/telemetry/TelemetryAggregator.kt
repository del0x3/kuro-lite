package com.kuro.lite.core.telemetry

import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
        "package_removed",
        "time_changed",
        "timezone_changed",
        "adb_state",
        "vpn_state",
        "airplane_mode",
        "permission_revoked",
        "admin_disabled",
        "usage_access_revoked",
        "notification_access_revoked",
        "safe_mode_boot",
        "uninstall_attempt"
    )

    private val sensitiveSettingsCategories = setOf(
        "accessibility", "device_admin", "app_info", "date_time", "dns_network", "developer_options"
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

    fun sanitizePath(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return "/"
        val path = try {
            URI(trimmed).rawPath
        } catch (_: Exception) {
            val noScheme = trimmed.substringAfter("://", "")
            if (noScheme.isEmpty()) trimmed else "/" + noScheme.substringAfter('/', "")
        }?.substringBefore('?')?.substringBefore('#')?.trim().orEmpty()
        val normalized = if (path.isBlank()) "/" else if (path.startsWith("/")) path else "/$path"
        return normalized.take(256)
    }

    fun hashShort(value: String): String {
        if (value.isBlank()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    fun categorizePackage(pkg: String): String {
        val lower = pkg.lowercase(Locale.ROOT)
        return when {
            lower in setOf(
                "com.anthropic.claude", "com.anthropic.aibo", "com.openai.chatgpt",
                "com.suno.android", "com.google.android.apps.bard"
            ) -> "ai"
            lower in setOf(
                "org.telegram.messenger", "com.discord", "com.bereal.ft",
                "com.gleb.wacourier", "com.whatsapp", "com.viber.voip"
            ) -> "messaging"
            lower in setOf(
                "com.google.android.youtube", "com.soundcloud.android", "com.spotify.music"
            ) -> "media"
            lower.contains("shadowfight") || lower.contains("game") ||
                lower.contains("nekki") || lower.contains("supercell") || lower.contains("roblox") -> "games"
            lower in setOf(
                "ua.privatbank.ap24", "com.ftband.mono", "ua.raiffeisen.myraif",
                "com.fuib.android.spot.online", "ua.gov.diia.app", "com.kyivdigital"
            ) -> "finance_gov"
            lower in setOf(
                "com.kuro.lite", "com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser"
            ) -> "browser"
            lower in setOf(
                "com.google.android.apps.docs.editors.sheets", "com.samsung.android.app.notes",
                "com.sec.android.app.shealth", "com.google.android.apps.maps", "com.bitwarden.authenticator"
            ) -> "productivity"
            lower in setOf(
                "com.android.settings", "com.kuro.launcher", "com.sec.android.app.launcher",
                "com.android.vending", "android"
            ) -> "system"
            else -> "other"
        }
    }

    fun reconcileUsageSessions(
        existingL1: List<TelemetrySessionRecord>,
        usageSpans: List<UsageSessionSpan>,
        ignoredPackages: Set<String>
    ): List<TelemetrySessionRecord> {
        val recovered = mutableListOf<TelemetrySessionRecord>()
        for (span in usageSpans) {
            if (span.pkg in ignoredPackages) continue
            val durSec = (span.endMs - span.startMs) / 1000L
            if (durSec < 1L) continue
            val spanLen = (span.endMs - span.startMs).coerceAtLeast(1L)

            val covered = existingL1.any { existing ->
                val overlapStart = max(existing.startMs - 2_000L, span.startMs)
                val overlapEnd = min(existing.endMs + 2_000L, span.endMs)
                val overlap = (overlapEnd - overlapStart).coerceAtLeast(0L)
                if (existing.pkg == span.pkg && overlap > 0L) {
                    true
                } else {
                    overlap.toDouble() / spanLen.toDouble() > 0.30
                }
            }
            if (!covered) {
                recovered.add(
                    TelemetrySessionRecord(
                        pkg = span.pkg,
                        startMs = span.startMs,
                        endMs = span.endMs,
                        durationSec = durSec,
                        afterUnlock = false,
                        duringEmergency = false,
                        source = "usagestats",
                        via = "recovered"
                    )
                )
            }
        }
        return recovered
    }

    fun detectReconcileMismatches(
        l1Sessions: List<TelemetrySessionRecord>,
        usageSpans: List<UsageSessionSpan>,
        ignoredPackages: Set<String>
    ): Map<String, Pair<Long, Long>> {
        val l1ByPkg = mutableMapOf<String, Long>()
        l1Sessions.filter { it.source != "usagestats" && it.pkg !in ignoredPackages }.forEach {
            l1ByPkg[it.pkg] = (l1ByPkg[it.pkg] ?: 0L) + it.durationSec
        }
        val l2ByPkg = mutableMapOf<String, Long>()
        usageSpans.filter { it.pkg !in ignoredPackages }.forEach { span ->
            val sec = ((span.endMs - span.startMs) / 1000L).coerceAtLeast(0L)
            if (sec > 0L) l2ByPkg[span.pkg] = (l2ByPkg[span.pkg] ?: 0L) + sec
        }
        val mismatches = linkedMapOf<String, Pair<Long, Long>>()
        for (pkg in (l1ByPkg.keys + l2ByPkg.keys).sorted()) {
            val l1Sec = l1ByPkg[pkg] ?: 0L
            val l2Sec = l2ByPkg[pkg] ?: 0L
            val diff = abs(l1Sec - l2Sec)
            val denom = max(l1Sec, l2Sec)
            if (diff >= 60L && denom > 0L && diff.toDouble() / denom.toDouble() > 0.10) {
                mismatches[pkg] = l1Sec to l2Sec
            }
        }
        return mismatches
    }

    fun recordBlockedAttempt(
        current: BlockedAttemptsDay,
        hour: Int,
        target: String,
        reason: String,
        timeStr: String,
        isNewEpisode: Boolean = true
    ): BlockedAttemptsDay {
        val hourKey = String.format(Locale.US, "%02d", hour.coerceIn(0, 23))
        val nextByHour = current.byHour.toMutableMap()
        nextByHour[hourKey] = (nextByHour[hourKey] ?: 0) + 1

        val nextEpisodesByHour = current.episodesByHour.toMutableMap()
        if (isNewEpisode) {
            nextEpisodesByHour[hourKey] = (nextEpisodesByHour[hourKey] ?: 0) + 1
        }

        val nextByTarget = current.byTarget.toMutableMap()
        val prevTarget = nextByTarget[target]
        nextByTarget[target] = if (prevTarget == null) {
            BlockedTargetStats(
                count = 1,
                lastReason = reason,
                times = listOf(timeStr),
                episodes = 1
            )
        } else {
            prevTarget.copy(
                count = prevTarget.count + 1,
                lastReason = reason,
                times = prevTarget.times + timeStr,
                episodes = prevTarget.episodes + if (isNewEpisode) 1 else 0
            )
        }

        return current.copy(
            totalAttempts = current.totalAttempts + 1,
            byHour = nextByHour,
            byTarget = nextByTarget,
            totalEpisodes = current.totalEpisodes + if (isNewEpisode) 1 else 0,
            episodesByHour = nextEpisodesByHour
        )
    }

    fun encodeBlockedAttemptsJson(day: BlockedAttemptsDay): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(TELEMETRY_SCHEMA_VERSION).append(",\n")
        sb.append("  \"date\": ").append(q(day.date)).append(",\n")
        sb.append("  \"totalAttempts\": ").append(day.totalAttempts).append(",\n")
        sb.append("  \"totalEpisodes\": ").append(day.totalEpisodes).append(",\n")
        appendIntMap(sb, "byHour", day.byHour.toSortedMap(), trailingComma = true)
        appendIntMap(sb, "episodesByHour", day.episodesByHour.toSortedMap(), trailingComma = true)

        sb.append("  \"byTarget\": {")
        val targets = day.byTarget.entries.sortedByDescending { it.value.count }
        if (targets.isNotEmpty()) {
            sb.append("\n")
            targets.forEachIndexed { idx, (target, stats) ->
                sb.append("    ").append(q(target)).append(": {\n")
                sb.append("      \"count\": ").append(stats.count).append(",\n")
                sb.append("      \"episodes\": ").append(stats.episodes).append(",\n")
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
        sb.append("{\"v\":").append(event.schemaVersion)
        sb.append(",\"ts\":").append(event.ts)
        sb.append(",\"date\":").append(q(event.date))
        sb.append(",\"time\":").append(q(event.time))
        if (event.tz.isNotEmpty()) sb.append(",\"tz\":").append(q(event.tz))
        sb.append(",\"src\":").append(q(event.source))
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
        return "{\"v\":${session.schemaVersion}," +
            "\"pkg\":${q(session.pkg)}," +
            "\"startMs\":${session.startMs}," +
            "\"endMs\":${session.endMs}," +
            "\"durationSec\":${session.durationSec}," +
            "\"afterUnlock\":${session.afterUnlock}," +
            "\"duringEmergency\":${session.duringEmergency}," +
            "\"src\":${q(session.source)}," +
            "\"fromPkg\":${q(session.fromPkg)}," +
            "\"via\":${q(session.via)}," +
            "\"clicks\":${session.clicks}," +
            "\"scrolls\":${session.scrolls}," +
            "\"longClicks\":${session.longClicks}," +
            "\"textEdits\":${session.textEdits}}"
    }

    fun encodeBrowserVisitLine(visit: BrowserVisitRecord): String {
        return "{\"v\":${visit.schemaVersion}," +
            "\"host\":${q(visit.host)}," +
            "\"path\":${q(visit.path)}," +
            "\"title\":${q(visit.title.take(200))}," +
            "\"ref\":${q(visit.referrerHost)}," +
            "\"nav\":${q(visit.navType)}," +
            "\"url\":${q(visit.fullUrl.take(512))}," +
            "\"startMs\":${visit.startMs}," +
            "\"endMs\":${visit.endMs}," +
            "\"durationSec\":${visit.durationSec}," +
            "\"isPdf\":${visit.isPdf}}"
    }

    fun encodeScreenTimeJson(date: String, updatedAtMs: Long, appsMs: Map<String, Long>): String {
        val sorted = appsMs.entries.filter { it.value > 0L }.sortedByDescending { it.value }
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(TELEMETRY_SCHEMA_VERSION).append(",\n")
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

    fun encodeCoverageJson(cov: CollectorCoverageDay): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(TELEMETRY_SCHEMA_VERSION).append(",\n")
        sb.append("  \"date\": ").append(q(cov.date)).append(",\n")
        sb.append("  \"l1Heartbeats\": ").append(cov.l1Heartbeats).append(",\n")
        sb.append("  \"l2Reconciles\": ").append(cov.l2Reconciles).append(",\n")
        sb.append("  \"l3Heartbeats\": ").append(cov.l3Heartbeats).append(",\n")
        sb.append("  \"l2RecoveredSessions\": ").append(cov.l2RecoveredSessions).append(",\n")
        sb.append("  \"reconcileMismatches\": ").append(cov.reconcileMismatches).append(",\n")
        appendIntMap(sb, "downReasons", cov.downReasons.toSortedMap(), trailingComma = true)
        sb.append("  \"activeMinutesByHour\": {")
        val sortedHours = cov.activeMinutesByHour.entries.sortedBy { it.key }
        if (sortedHours.isNotEmpty()) {
            sb.append("\n")
            sortedHours.forEachIndexed { idx, (hour, mins) ->
                val sortedMins = mins.sorted()
                sb.append("    ").append(q(hour)).append(": [")
                sortedMins.forEachIndexed { mIdx, m ->
                    if (mIdx > 0) sb.append(", ")
                    sb.append(m)
                }
                sb.append("]")
                if (idx < sortedHours.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("}\n}")
        return sb.toString()
    }

    fun parseCoverageJson(json: String): CollectorCoverageDay? {
        val map = MiniJsonParser.parseObject(json) ?: return null
        val date = map["date"] as? String ?: return null
        val l1 = (map["l1Heartbeats"] as? Number)?.toInt() ?: 0
        val l2 = (map["l2Reconciles"] as? Number)?.toInt() ?: 0
        val l3 = (map["l3Heartbeats"] as? Number)?.toInt() ?: 0
        val recovered = (map["l2RecoveredSessions"] as? Number)?.toInt() ?: 0
        val mismatches = (map["reconcileMismatches"] as? Number)?.toInt() ?: 0
        @Suppress("UNCHECKED_CAST")
        val rawDown = map["downReasons"] as? Map<String, Any?> ?: emptyMap()
        val downReasons = rawDown.entries.mapNotNull { (k, v) -> (v as? Number)?.toInt()?.let { k to it } }.toMap()
        @Suppress("UNCHECKED_CAST")
        val rawHours = map["activeMinutesByHour"] as? Map<String, Any?> ?: emptyMap()
        val activeMinutes = buildMap<String, Set<Int>> {
            for ((h, rawList) in rawHours) {
                @Suppress("UNCHECKED_CAST")
                val list = rawList as? List<Any?> ?: continue
                put(h, list.mapNotNull { (it as? Number)?.toInt() }.toSet())
            }
        }
        return CollectorCoverageDay(
            date = date,
            activeMinutesByHour = activeMinutes,
            l1Heartbeats = l1,
            l2Reconciles = l2,
            l3Heartbeats = l3,
            l2RecoveredSessions = recovered,
            reconcileMismatches = mismatches,
            downReasons = downReasons
        )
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
        val source = map["src"] as? String ?: "l1"
        val tz = map["tz"] as? String ?: ""
        val schemaVersion = (map["v"] as? Number)?.toInt() ?: 1
        return TelemetryEventRecord(
            ts = ts,
            date = date,
            time = time,
            type = type,
            detail = detail,
            source = source,
            tz = tz,
            schemaVersion = schemaVersion
        )
    }

    fun parseSessionLine(line: String): TelemetrySessionRecord? {
        val map = MiniJsonParser.parseObject(line) ?: return null
        val pkg = map["pkg"] as? String ?: return null
        val startMs = (map["startMs"] as? Number)?.toLong() ?: return null
        val endMs = (map["endMs"] as? Number)?.toLong() ?: return null
        val durationSec = (map["durationSec"] as? Number)?.toLong() ?: return null
        val afterUnlock = map["afterUnlock"] as? Boolean ?: false
        val duringEmergency = map["duringEmergency"] as? Boolean ?: false
        val source = map["src"] as? String ?: "l1"
        val fromPkg = map["fromPkg"] as? String ?: ""
        val via = map["via"] as? String ?: "unknown"
        val clicks = (map["clicks"] as? Number)?.toInt() ?: 0
        val scrolls = (map["scrolls"] as? Number)?.toInt() ?: 0
        val longClicks = (map["longClicks"] as? Number)?.toInt() ?: 0
        val textEdits = (map["textEdits"] as? Number)?.toInt() ?: 0
        val schemaVersion = (map["v"] as? Number)?.toInt() ?: 1
        return TelemetrySessionRecord(
            pkg = pkg,
            startMs = startMs,
            endMs = endMs,
            durationSec = durationSec,
            afterUnlock = afterUnlock,
            duringEmergency = duringEmergency,
            source = source,
            fromPkg = fromPkg,
            via = via,
            clicks = clicks,
            scrolls = scrolls,
            longClicks = longClicks,
            textEdits = textEdits,
            schemaVersion = schemaVersion
        )
    }

    fun parseBrowserVisitLine(line: String): BrowserVisitRecord? {
        val map = MiniJsonParser.parseObject(line) ?: return null
        val host = map["host"] as? String ?: return null
        val startMs = (map["startMs"] as? Number)?.toLong() ?: return null
        val endMs = (map["endMs"] as? Number)?.toLong() ?: return null
        val durationSec = (map["durationSec"] as? Number)?.toLong() ?: return null
        val isPdf = map["isPdf"] as? Boolean ?: false
        val path = map["path"] as? String ?: "/"
        val title = map["title"] as? String ?: ""
        val ref = map["ref"] as? String ?: ""
        val nav = map["nav"] as? String ?: "link"
        val fullUrl = map["url"] as? String ?: ""
        val schemaVersion = (map["v"] as? Number)?.toInt() ?: 2
        return BrowserVisitRecord(
            host = host,
            startMs = startMs,
            endMs = endMs,
            durationSec = durationSec,
            isPdf = isPdf,
            path = path,
            title = title,
            referrerHost = ref,
            navType = nav,
            fullUrl = fullUrl,
            schemaVersion = schemaVersion
        )
    }

    fun parseBlockedAttemptsJson(json: String): BlockedAttemptsDay? {
        val map = MiniJsonParser.parseObject(json) ?: return null
        val date = map["date"] as? String ?: return null
        val totalAttempts = (map["totalAttempts"] as? Number)?.toInt() ?: 0
        val totalEpisodes = (map["totalEpisodes"] as? Number)?.toInt() ?: totalAttempts

        @Suppress("UNCHECKED_CAST")
        val rawByHour = map["byHour"] as? Map<String, Any?> ?: emptyMap()
        val byHour = rawByHour.entries.mapNotNull { (k, v) ->
            (v as? Number)?.toInt()?.let { k to it }
        }.toMap()

        @Suppress("UNCHECKED_CAST")
        val rawEpByHour = map["episodesByHour"] as? Map<String, Any?>
        val episodesByHour = rawEpByHour?.entries?.mapNotNull { (k, v) ->
            (v as? Number)?.toInt()?.let { k to it }
        }?.toMap() ?: byHour

        @Suppress("UNCHECKED_CAST")
        val rawByTarget = map["byTarget"] as? Map<String, Any?> ?: emptyMap()
        val byTarget = buildMap {
            for ((target, rawObj) in rawByTarget) {
                @Suppress("UNCHECKED_CAST")
                val targetMap = rawObj as? Map<String, Any?> ?: continue
                val count = (targetMap["count"] as? Number)?.toInt() ?: continue
                val episodes = (targetMap["episodes"] as? Number)?.toInt() ?: count
                val lastReason = targetMap["lastReason"] as? String ?: ""
                @Suppress("UNCHECKED_CAST")
                val times = (targetMap["times"] as? List<Any?>).orEmpty().mapNotNull { it as? String }
                put(target, BlockedTargetStats(count = count, lastReason = lastReason, times = times, episodes = episodes))
            }
        }
        return BlockedAttemptsDay(
            date = date,
            totalAttempts = totalAttempts,
            byHour = byHour,
            byTarget = byTarget,
            totalEpisodes = totalEpisodes,
            episodesByHour = episodesByHour
        )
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
        zoneId: ZoneId = ZoneId.systemDefault(),
        coverage: CollectorCoverageDay? = null
    ): String {
        val totalScreenMin = screenTimeMs.values.sum() / 60_000L
        val realActiveScreenTimeMin = sessions.sumOf { it.durationSec } / 60L
        val topSystemApps = screenTimeMs.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(12)

        val realAppsSec = mutableMapOf<String, Long>()
        val categoriesSec = mutableMapOf<String, Long>()
        val appsByHourSec = mutableMapOf<String, MutableMap<String, Long>>()
        var histUnder15s = 0
        var hist15to60s = 0
        var hist1to5m = 0
        var hist5to20m = 0
        var histOver20m = 0

        var totalClicks = 0
        var totalScrolls = 0
        var totalLongClicks = 0
        var totalTextEdits = 0
        val appInteractions = mutableMapOf<String, Int>()
        var notifPullCount = 0
        val notifPullByApp = mutableMapOf<String, Int>()

        val unlockEvents = events.filter { it.type == "user_present" }
        val unlockCount = unlockEvents.size
        val unlocksByHour = mutableMapOf<String, Int>()
        unlockEvents.forEach { ev ->
            val hour = ev.time.take(2)
            if (hour.length == 2) unlocksByHour[hour] = (unlocksByHour[hour] ?: 0) + 1
        }

        val impulseBursts = events.count { it.type == "impulse_burst" }

        val firstApps = mutableMapOf<String, Int>()
        val activeSecByHour = mutableMapOf<String, Long>()
        val nightAppsSec = mutableMapOf<String, Long>()
        var nightActiveSec = 0L

        val sortedSessions = sessions.sortedBy { it.startMs }
        sortedSessions.forEach { s ->
            realAppsSec[s.pkg] = (realAppsSec[s.pkg] ?: 0L) + s.durationSec
            val cat = categorizePackage(s.pkg)
            categoriesSec[cat] = (categoriesSec[cat] ?: 0L) + s.durationSec

            when {
                s.durationSec < 15L -> histUnder15s++
                s.durationSec < 60L -> hist15to60s++
                s.durationSec < 300L -> hist1to5m++
                s.durationSec < 1200L -> hist5to20m++
                else -> histOver20m++
            }

            if (s.afterUnlock) {
                firstApps[s.pkg] = (firstApps[s.pkg] ?: 0) + 1
            }
            if (s.via == "notification") {
                notifPullCount++
                notifPullByApp[s.pkg] = (notifPullByApp[s.pkg] ?: 0) + 1
            }
            totalClicks += s.clicks
            totalScrolls += s.scrolls
            totalLongClicks += s.longClicks
            totalTextEdits += s.textEdits
            val interSum = s.clicks + s.longClicks + s.scrolls + s.textEdits
            if (interSum > 0) {
                appInteractions[s.pkg] = (appInteractions[s.pkg] ?: 0) + interSum
            }

            val zdt = Instant.ofEpochMilli(s.startMs).atZone(zoneId)
            val h = String.format(Locale.US, "%02d", zdt.hour)
            activeSecByHour[h] = (activeSecByHour[h] ?: 0L) + s.durationSec
            val hourApps = appsByHourSec.getOrPut(h) { mutableMapOf() }
            hourApps[s.pkg] = (hourApps[s.pkg] ?: 0L) + s.durationSec

            if (h in nightHours) {
                nightActiveSec += s.durationSec
                nightAppsSec[s.pkg] = (nightAppsSec[s.pkg] ?: 0L) + s.durationSec
            }
        }

        val topRealAppsMin = realAppsSec.entries
            .sortedByDescending { it.value }
            .take(12)
            .associate { it.key to (it.value / 60L) }
        val categoriesMin = categoriesSec.entries
            .sortedByDescending { it.value }
            .associate { it.key to (it.value / 60L) }
        val activeMinutesByHour = activeSecByHour.mapValues { (_, sec) -> sec / 60L }

        val totalSessionSec = sortedSessions.sumOf { it.durationSec }
        val avgSessionSec = if (sortedSessions.isNotEmpty()) totalSessionSec / sortedSessions.size else 0L
        val longestSession = sortedSessions.maxByOrNull { it.durationSec }
        var appSwitches = 0
        for (i in 1 until sortedSessions.size) {
            if (sortedSessions[i].pkg != sortedSessions[i - 1].pkg) appSwitches++
        }

        // Derived behavioral metrics
        val checkingRatePct = if (sortedSessions.isNotEmpty()) (histUnder15s * 100) / sortedSessions.size else 0
        var reopenLoopsCount = 0
        val reopenPairs = mutableMapOf<String, Int>()
        for (i in 2 until sortedSessions.size) {
            val a = sortedSessions[i - 2]
            val b = sortedSessions[i - 1]
            val c = sortedSessions[i]
            if (a.pkg == c.pkg && b.pkg != a.pkg && c.startMs - a.endMs in 0L..30_000L) {
                reopenLoopsCount++
                val pairKey = "${a.pkg}->${b.pkg}->${c.pkg}"
                reopenPairs[pairKey] = (reopenPairs[pairKey] ?: 0) + 1
            }
        }

        val blockSubstitution = mutableMapOf<String, Int>()
        events.filter { it.type == "post_block_action" }.forEach { ev ->
            val t = ev.detail["target"] ?: "unknown"
            val next = ev.detail["nextPkg"] ?: "unknown"
            val key = "$t -> $next"
            blockSubstitution[key] = (blockSubstitution[key] ?: 0) + 1
        }

        val allHours = (blockedDay.episodesByHour.keys + unlocksByHour.keys).distinct()
        val vulnerableHours = allHours
            .sortedByDescending { h -> (blockedDay.episodesByHour[h] ?: 0) * 3 + (unlocksByHour[h] ?: 0) }
            .take(3)

        val unlockToFirstAppSecs = mutableListOf<Long>()
        val unlockTimes = unlockEvents.map { it.ts }
        if (unlockTimes.isNotEmpty()) {
            sortedSessions.filter { it.afterUnlock }.forEach { s ->
                val priorUnlock = unlockTimes.lastOrNull { it <= s.startMs }
                if (priorUnlock != null) {
                    val delta = (s.startMs - priorUnlock) / 1000L
                    if (delta in 0L..60L) unlockToFirstAppSecs.add(delta)
                }
            }
        }
        val avgUnlockToFirstAppSec = if (unlockToFirstAppSecs.isNotEmpty()) {
            unlockToFirstAppSecs.sum() / unlockToFirstAppSecs.size
        } else {
            0L
        }

        val unlockToBlockSecs = events
            .filter { it.type == "guard_denied" }
            .mapNotNull { it.detail["secSinceUnlock"]?.toLongOrNull() }
            .filter { it in 0L..120L }
        val avgUnlockToFirstBlockSec = if (unlockToBlockSecs.isNotEmpty()) {
            unlockToBlockSecs.sum() / unlockToBlockSecs.size
        } else {
            0L
        }

        var longestIdleGapMin = 0L
        for (i in 1 until sortedSessions.size) {
            val prevEnd = sortedSessions[i - 1].endMs
            val nextStart = sortedSessions[i].startMs
            val hPrev = Instant.ofEpochMilli(prevEnd).atZone(zoneId).hour
            val hNext = Instant.ofEpochMilli(nextStart).atZone(zoneId).hour
            if (hPrev in 7..22 && hNext in 7..22 && nextStart > prevEnd) {
                val gapMin = (nextStart - prevEnd) / 60_000L
                if (gapMin > longestIdleGapMin) longestIdleGapMin = gapMin
            }
        }

        val notifPullRatioPct = if (sortedSessions.isNotEmpty()) (notifPullCount * 100) / sortedSessions.size else 0

        // Alarms / Rituals
        val alarmStarts = events.count { it.type == "alarm_ring_start" }
        val alarmDismisses = events.filter { it.type == "alarm_dismissed" }
        val alarmWrongScans = events.count {
            it.type in setOf("alarm_wrong_barcode", "alarm_duplicate_barcode", "alarm_math_wrong")
        }
        val alarmRebootResumes = events.count { it.type == "alarm_reboot_resumed" }
        val alarmPreCompletions = events.count { it.type == "ritual_precompleted" }
        val ritualDetails = buildList {
            events.filter { it.type == "ritual_precompleted" }.forEach { ev ->
                val slot = ev.detail["slot"] ?: "?"
                val dur = ev.detail["durationSec"] ?: "?"
                add("pre:$slot:${dur}s")
            }
            alarmDismisses.forEach { ev ->
                val slot = ev.detail["slot"] ?: "?"
                val m = ev.detail["method"] ?: "unknown"
                val dur = ev.detail["ringDurationSec"] ?: "?"
                val wrong = ev.detail["wrongAttempts"] ?: "0"
                add("alarm:$slot:$m:${dur}s:w$wrong")
            }
        }

        val emergencyCount = events.count { it.type == "emergency_activated" }
        val emergencyApps = sortedSessions.filter { it.duringEmergency }.map { it.pkg }.distinct().sorted()

        val nightActivations = events.count { it.type == "night_activated" }
        val nightRestores = events.count { it.type == "night_restored" || it.type == "night_owner_reset" }
        val nightOverrides = events.count { it.type == "night_temp_brightness_override" }
        val nightTampers = events.count { it.type == "night_manual_tamper" }
        val nightUnlocks = unlocksByHour.entries.filter { it.key in nightHours }.sumOf { it.value }
        val nightBlockedAttempts = blockedDay.byHour.entries.filter { it.key in nightHours }.sumOf { it.value }

        val tamperBreakdown = linkedMapOf<String, Int>()
        var circumventionScore = 0
        events.forEach { ev ->
            val key = when {
                ev.type in tamperEventTypes -> ev.type
                ev.type == "guard_denied" && ev.detail["reason"] == "SELF_PROTECTION" -> "self_protection_denied"
                ev.type == "settings_probe" && ev.detail["category"] in sensitiveSettingsCategories -> "settings_probe_sensitive"
                else -> null
            }
            if (key != null) {
                tamperBreakdown[key] = (tamperBreakdown[key] ?: 0) + 1
                circumventionScore += when (key) {
                    "time_changed", "safe_mode_boot", "admin_disabled", "uninstall_attempt" -> 5
                    "removal_requested", "dns_tamper", "browser_role_changed", "permission_revoked", "usage_access_revoked" -> 4
                    "adb_state" -> if (ev.detail["adb"] == "1") 3 else 0
                    "home_role_changed", "self_protection_denied" -> 3
                    "vpn_state" -> if (ev.detail["vpn"] == "true") 2 else 0
                    "notification_access_revoked", "settings_probe_sensitive" -> 2
                    else -> 1
                }
            }
        }
        val tamperCount = tamperBreakdown.values.sum()

        // Notifications
        val notifPosted = events.filter { it.type == "notif_posted" }
        val notifClicked = events.count { it.type == "notif_removed" && it.detail["reason"] == "clicked" }
        val notifDismissed = events.count { it.type == "notif_removed" && (it.detail["reason"]?.startsWith("dismissed") == true) }
        val notifTopPkgs = mutableMapOf<String, Int>()
        notifPosted.forEach { ev ->
            val p = ev.detail["pkg"] ?: return@forEach
            notifTopPkgs[p] = (notifTopPkgs[p] ?: 0) + 1
        }

        // Device Context
        val batteryLevels = events.mapNotNull { it.detail["batteryPct"]?.toIntOrNull() }.filter { it in 0..100 }
        val batteryTemps = events.mapNotNull { it.detail["batteryTempC"]?.toDoubleOrNull() }
        val wifiSsids = events.mapNotNull { it.detail["ssid"]?.takeIf { s -> s.isNotBlank() && s != "<unknown ssid>" } }.distinct().sorted()
        val chargingSessions = events.count { it.type == "charging_start" }
        val networkSwitches = events.count { it.type == "network_changed" }
        val adbDetected = events.any { it.type == "adb_state" && it.detail["adb"] == "1" } ||
            events.any { it.type == "device_context" && it.detail["adb"] == "1" }
        val vpnDetected = events.any { it.type == "vpn_state" && it.detail["vpn"] == "true" } ||
            events.any { it.type == "device_context" && it.detail["vpn"] == "true" }

        // Browser
        val browserTotalSec = browserVisits.sumOf { it.durationSec }
        val browserTopSites = mutableMapOf<String, Long>()
        val browserTopPaths = mutableMapOf<String, Long>()
        browserVisits.forEach { v ->
            browserTopSites[v.host] = (browserTopSites[v.host] ?: 0L) + v.durationSec
            val pathKey = "${v.host}${v.path}"
            browserTopPaths[pathKey] = (browserTopPaths[pathKey] ?: 0L) + v.durationSec
        }
        val browserBlockedCount = events.count { it.type == "browser_blocked" }
        val browserPdfCount = events.count { it.type == "browser_pdf_opened" } + browserVisits.count { it.isPdf }
        val downloadsStarted = events.count { it.type == "download_started" }
        val downloadsBlocked = events.count { it.type == "download_blocked" }
        val paymentRedirects = events.count { it.type == "payment_redirect" }

        // Coverage
        val coveragePerHour = linkedMapOf<String, Int>()
        var coveredHoursCount = 0
        var activeBucketHours = 0
        for (h in 0..23) {
            val hk = String.format(Locale.US, "%02d", h)
            val mins = coverage?.activeMinutesByHour?.get(hk)?.size ?: 0
            val hasActivity = (activeSecByHour[hk] ?: 0L) > 0L || (unlocksByHour[hk] ?: 0) > 0
            val pct = when {
                mins > 0 -> ((mins * 100) / 60).coerceIn(10, 100)
                hasActivity -> 50
                else -> 0
            }
            coveragePerHour[hk] = pct
            if (mins > 0 || hasActivity) activeBucketHours++
            if (pct >= 50) coveredHoursCount++
        }
        val overallCoveragePct = if (coverage != null && coverage.activeMinutesByHour.isNotEmpty()) {
            val activeTotal = coverage.activeMinutesByHour.values.sumOf { it.size }
            ((activeTotal * 100) / (coverage.activeMinutesByHour.size * 60)).coerceIn(0, 100)
        } else if (activeBucketHours > 0) {
            (coveredHoursCount * 100) / activeBucketHours
        } else {
            0
        }
        val dataQualityScore = (
            overallCoveragePct -
                (coverage?.reconcileMismatches ?: 0) * 5 -
                (coverage?.downReasons?.values?.sum() ?: 0) * 10
            ).coerceIn(0, 100)

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(TELEMETRY_SCHEMA_VERSION).append(",\n")
        sb.append("  \"date\": ").append(q(date)).append(",\n")
        sb.append("  \"updatedAt\": ").append(updatedAtMs).append(",\n")
        sb.append("  \"totalScreenTimeMin\": ").append(totalScreenMin).append(",\n")
        sb.append("  \"realActiveScreenTimeMin\": ").append(realActiveScreenTimeMin).append(",\n")
        sb.append("  \"unlockCount\": ").append(unlockCount).append(",\n")
        appendIntMap(sb, "unlocksByHour", unlocksByHour.toSortedMap(), trailingComma = true)
        sb.append("  \"blockedAttemptsTotal\": ").append(blockedDay.totalAttempts).append(",\n")
        sb.append("  \"blockedEpisodesTotal\": ").append(blockedDay.totalEpisodes).append(",\n")
        appendIntMap(sb, "blockedByHour", blockedDay.byHour.toSortedMap(), trailingComma = true)
        appendIntMap(sb, "blockedEpisodesByHour", blockedDay.episodesByHour.toSortedMap(), trailingComma = true)
        sb.append("  \"impulseBursts\": ").append(impulseBursts).append(",\n")

        sb.append("  \"sessionsStats\": {\n")
        sb.append("    \"totalSessions\": ").append(sortedSessions.size).append(",\n")
        sb.append("    \"shortUnder15s\": ").append(histUnder15s).append(",\n")
        sb.append("    \"appSwitches\": ").append(appSwitches).append(",\n")
        sb.append("    \"avgSessionSec\": ").append(avgSessionSec).append(",\n")
        sb.append("    \"longestSessionPkg\": ").append(q(longestSession?.pkg ?: "none")).append(",\n")
        sb.append("    \"longestSessionSec\": ").append(longestSession?.durationSec ?: 0L).append("\n")
        sb.append("  },\n")

        sb.append("  \"sessionLengthHistogram\": {\n")
        sb.append("    \"under15s\": ").append(histUnder15s).append(",\n")
        sb.append("    \"15to60s\": ").append(hist15to60s).append(",\n")
        sb.append("    \"1to5m\": ").append(hist1to5m).append(",\n")
        sb.append("    \"5to20m\": ").append(hist5to20m).append(",\n")
        sb.append("    \"over20m\": ").append(histOver20m).append("\n")
        sb.append("  },\n")

        appendLongMap(sb, "activeMinutesByHour", activeMinutesByHour.toSortedMap(), trailingComma = true)
        appendLongMap(sb, "topAppsMin", topRealAppsMin, trailingComma = true)
        appendLongMap(sb, "topAppsMinSystem", topSystemApps.associate { it.key to (it.value / 60_000L) }, trailingComma = true)
        appendLongMap(sb, "categoriesMin", categoriesMin, trailingComma = true)

        sb.append("  \"appsByHour\": {")
        val sortedAppsHours = appsByHourSec.entries.sortedBy { it.key }
        if (sortedAppsHours.isNotEmpty()) {
            sb.append("\n")
            sortedAppsHours.forEachIndexed { idx, (h, pkgMap) ->
                val top5 = pkgMap.entries.sortedByDescending { it.value }.take(5)
                sb.append("    ").append(q(h)).append(": {")
                top5.forEachIndexed { pIdx, (pkg, sec) ->
                    if (pIdx > 0) sb.append(", ")
                    sb.append(q(pkg)).append(": ").append(sec / 60L)
                }
                sb.append("}")
                if (idx < sortedAppsHours.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("},\n")

        appendIntMap(
            sb,
            "firstAppsAfterUnlock",
            firstApps.entries.sortedByDescending { it.value }.take(8).associate { it.toPair() },
            trailingComma = true
        )

        sb.append("  \"derived\": {\n")
        sb.append("    \"checkingRatePct\": ").append(checkingRatePct).append(",\n")
        sb.append("    \"reopenLoopsCount\": ").append(reopenLoopsCount).append(",\n")
        appendIntMap(
            sb,
            "topReopenPairs",
            reopenPairs.entries.sortedByDescending { it.value }.take(5).associate { it.toPair() },
            trailingComma = true,
            indent = "    "
        )
        appendIntMap(
            sb,
            "blockSubstitution",
            blockSubstitution.entries.sortedByDescending { it.value }.take(10).associate { it.toPair() },
            trailingComma = true,
            indent = "    "
        )
        appendStringList(sb, "vulnerableHours", vulnerableHours, trailingComma = true, indent = "    ")
        sb.append("    \"avgUnlockToFirstAppSec\": ").append(avgUnlockToFirstAppSec).append(",\n")
        sb.append("    \"avgUnlockToFirstBlockSec\": ").append(avgUnlockToFirstBlockSec).append(",\n")
        sb.append("    \"longestIdleGapMin\": ").append(longestIdleGapMin).append(",\n")
        sb.append("    \"notifPullRatioPct\": ").append(notifPullRatioPct).append(",\n")
        appendIntMap(
            sb,
            "topNotifPullApps",
            notifPullByApp.entries.sortedByDescending { it.value }.take(5).associate { it.toPair() },
            trailingComma = true,
            indent = "    "
        )
        sb.append("    \"nightLeakMin\": ").append(nightActiveSec / 60L).append(",\n")
        sb.append("    \"circumventionScore\": ").append(circumventionScore).append("\n")
        sb.append("  },\n")

        sb.append("  \"coverage\": {\n")
        sb.append("    \"overallPct\": ").append(overallCoveragePct).append(",\n")
        sb.append("    \"dataQualityScore\": ").append(dataQualityScore).append(",\n")
        sb.append("    \"l1Heartbeats\": ").append(coverage?.l1Heartbeats ?: 0).append(",\n")
        sb.append("    \"l2Reconciles\": ").append(coverage?.l2Reconciles ?: 0).append(",\n")
        sb.append("    \"l3Heartbeats\": ").append(coverage?.l3Heartbeats ?: 0).append(",\n")
        sb.append("    \"l2RecoveredSessions\": ").append(coverage?.l2RecoveredSessions ?: 0).append(",\n")
        sb.append("    \"reconcileMismatches\": ").append(coverage?.reconcileMismatches ?: 0).append(",\n")
        appendIntMap(sb, "perHour", coveragePerHour, trailingComma = false, indent = "    ")
        sb.append("  },\n")

        sb.append("  \"interactions\": {\n")
        sb.append("    \"totalClicks\": ").append(totalClicks).append(",\n")
        sb.append("    \"totalLongClicks\": ").append(totalLongClicks).append(",\n")
        sb.append("    \"totalScrolls\": ").append(totalScrolls).append(",\n")
        sb.append("    \"totalTextEdits\": ").append(totalTextEdits).append(",\n")
        appendIntMap(
            sb,
            "topInteractiveApps",
            appInteractions.entries.sortedByDescending { it.value }.take(8).associate { it.toPair() },
            trailingComma = false,
            indent = "    "
        )
        sb.append("  },\n")

        sb.append("  \"notifications\": {\n")
        sb.append("    \"postedTotal\": ").append(notifPosted.size).append(",\n")
        sb.append("    \"clickedTotal\": ").append(notifClicked).append(",\n")
        sb.append("    \"dismissedTotal\": ").append(notifDismissed).append(",\n")
        appendIntMap(
            sb,
            "topPackages",
            notifTopPkgs.entries.sortedByDescending { it.value }.take(8).associate { it.toPair() },
            trailingComma = false,
            indent = "    "
        )
        sb.append("  },\n")

        sb.append("  \"deviceContext\": {\n")
        sb.append("    \"batteryMinPct\": ").append(batteryLevels.minOrNull() ?: -1).append(",\n")
        sb.append("    \"batteryMaxPct\": ").append(batteryLevels.maxOrNull() ?: -1).append(",\n")
        sb.append("    \"batteryTempMaxC\": ").append(batteryTemps.maxOrNull() ?: -1.0).append(",\n")
        sb.append("    \"chargingSessions\": ").append(chargingSessions).append(",\n")
        sb.append("    \"networkSwitches\": ").append(networkSwitches).append(",\n")
        sb.append("    \"adbDetected\": ").append(adbDetected).append(",\n")
        sb.append("    \"vpnDetected\": ").append(vpnDetected).append(",\n")
        appendStringList(sb, "wifiSsids", wifiSsids, trailingComma = false, indent = "    ")
        sb.append("  },\n")

        sb.append("  \"alarms\": {\n")
        sb.append("    \"rings\": ").append(alarmStarts).append(",\n")
        sb.append("    \"dismissals\": ").append(alarmDismisses.size).append(",\n")
        sb.append("    \"preCompletions\": ").append(alarmPreCompletions).append(",\n")
        sb.append("    \"wrongAttempts\": ").append(alarmWrongScans).append(",\n")
        sb.append("    \"rebootResumes\": ").append(alarmRebootResumes).append(",\n")
        val methods = alarmDismisses.map { ev ->
            val m = ev.detail["method"] ?: "unknown"
            val dur = ev.detail["ringDurationSec"] ?: "?"
            "$m:${dur}s"
        }
        appendStringList(sb, "methods", methods, trailingComma = true, indent = "    ")
        appendStringList(sb, "ritualDetails", ritualDetails, trailingComma = false, indent = "    ")
        sb.append("  },\n")

        sb.append("  \"emergency\": {\n")
        sb.append("    \"activations\": ").append(emergencyCount).append(",\n")
        appendStringList(sb, "appsOpenedDuringEmergency", emergencyApps, trailingComma = false, indent = "    ")
        sb.append("  },\n")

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
        sb.append("    \"downloadsStarted\": ").append(downloadsStarted).append(",\n")
        sb.append("    \"downloadsBlocked\": ").append(downloadsBlocked).append(",\n")
        sb.append("    \"paymentRedirects\": ").append(paymentRedirects).append(",\n")
        appendLongMap(
            sb,
            "topSitesSec",
            browserTopSites.entries.sortedByDescending { it.value }.take(12).associate { it.toPair() },
            trailingComma = true,
            indent = "    "
        )
        appendLongMap(
            sb,
            "topPaths",
            browserTopPaths.entries.sortedByDescending { it.value }.take(10).associate { it.toPair() },
            trailingComma = false,
            indent = "    "
        )
        sb.append("  },\n")

        sb.append("  \"tamperCount\": ").append(tamperCount).append(",\n")
        appendIntMap(sb, "tamperBreakdown", tamperBreakdown, trailingComma = false)
        sb.append("}")
        return sb.toString()
    }

    fun encodeMonthlyIndexJson(month: String, days: Map<String, MonthlyIndexDay>): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(TELEMETRY_SCHEMA_VERSION).append(",\n")
        sb.append("  \"month\": ").append(q(month)).append(",\n")
        sb.append("  \"days\": {")
        val sorted = days.entries.sortedBy { it.key }
        if (sorted.isNotEmpty()) {
            sb.append("\n")
            sorted.forEachIndexed { idx, (date, d) ->
                sb.append("    ").append(q(date)).append(": {")
                sb.append("\"realActiveMin\": ").append(d.realActiveMin).append(", ")
                sb.append("\"totalSystemMin\": ").append(d.totalSystemMin).append(", ")
                sb.append("\"unlocks\": ").append(d.unlocks).append(", ")
                sb.append("\"blockedEpisodes\": ").append(d.blockedEpisodes).append(", ")
                sb.append("\"circumventionScore\": ").append(d.circumventionScore).append(", ")
                sb.append("\"coveragePct\": ").append(d.coveragePct).append(", ")
                sb.append("\"dataQualityScore\": ").append(d.dataQualityScore).append(", ")
                sb.append("\"topApp\": ").append(q(d.topApp)).append(", ")
                sb.append("\"ritualsDone\": ").append(d.ritualsDone).append("}")
                if (idx < sorted.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("  ")
        }
        sb.append("}\n}")
        return sb.toString()
    }

    fun parseMonthlyIndexJson(json: String): MutableMap<String, MonthlyIndexDay> {
        val map = MiniJsonParser.parseObject(json) ?: return linkedMapOf()
        @Suppress("UNCHECKED_CAST")
        val rawDays = map["days"] as? Map<String, Any?> ?: return linkedMapOf()
        val out = linkedMapOf<String, MonthlyIndexDay>()
        for ((date, rawObj) in rawDays) {
            @Suppress("UNCHECKED_CAST")
            val d = rawObj as? Map<String, Any?> ?: continue
            out[date] = MonthlyIndexDay(
                date = date,
                realActiveMin = (d["realActiveMin"] as? Number)?.toLong() ?: 0L,
                totalSystemMin = (d["totalSystemMin"] as? Number)?.toLong() ?: 0L,
                unlocks = (d["unlocks"] as? Number)?.toInt() ?: 0,
                blockedEpisodes = (d["blockedEpisodes"] as? Number)?.toInt() ?: 0,
                circumventionScore = (d["circumventionScore"] as? Number)?.toInt() ?: 0,
                coveragePct = (d["coveragePct"] as? Number)?.toInt() ?: 0,
                dataQualityScore = (d["dataQualityScore"] as? Number)?.toInt() ?: 0,
                topApp = d["topApp"] as? String ?: "none",
                ritualsDone = (d["ritualsDone"] as? Number)?.toInt() ?: 0
            )
        }
        return out
    }

    private fun appendStringList(
        sb: StringBuilder,
        key: String,
        items: List<String>,
        trailingComma: Boolean,
        indent: String = "  "
    ) {
        sb.append(indent).append(q(key)).append(": [")
        items.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(", ")
            sb.append(q(item))
        }
        sb.append("]")
        if (trailingComma) sb.append(",")
        sb.append("\n")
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
