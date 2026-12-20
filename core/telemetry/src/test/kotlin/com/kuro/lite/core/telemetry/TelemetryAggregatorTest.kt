package com.kuro.lite.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class TelemetryAggregatorTest {

    @Test
    fun sanitizesHostAndPathWithoutLeakingQueriesOrCredentials() {
        assertEquals(
            "pornhub.com",
            TelemetryAggregator.sanitizeHost("https://user:pass@PornHub.com/video/123?token=secret")
        )
        assertEquals(
            "example.org",
            TelemetryAggregator.sanitizeHost("http://example.org:8080/path?q=test")
        )
        assertEquals("unknown", TelemetryAggregator.sanitizeHost("   "))
        assertEquals(
            "/video/123",
            TelemetryAggregator.sanitizePath("https://user:pass@PornHub.com/video/123?token=secret#top")
        )
        assertEquals("/", TelemetryAggregator.sanitizePath("https://example.org"))
        assertEquals(8, TelemetryAggregator.hashShort("4820001234567").length)
        assertEquals("ai", TelemetryAggregator.categorizePackage("com.anthropic.claude"))
        assertEquals("messaging", TelemetryAggregator.categorizePackage("org.telegram.messenger"))
    }

    @Test
    fun aggregatesHourlyAndPerTargetBlockedAttemptsWithEpisodeDedup() {
        var day = BlockedAttemptsDay(date = "2026-12-09")
        day = TelemetryAggregator.recordBlockedAttempt(day, 15, "com.google.android.youtube", "MANDATORY_BLOCKED", "15:01:02", isNewEpisode = true)
        day = TelemetryAggregator.recordBlockedAttempt(day, 15, "com.google.android.youtube", "MANDATORY_BLOCKED", "15:01:03", isNewEpisode = false)
        day = TelemetryAggregator.recordBlockedAttempt(day, 15, "com.google.android.youtube", "MANDATORY_BLOCKED", "15:10:44", isNewEpisode = true)
        day = TelemetryAggregator.recordBlockedAttempt(day, 21, "telegram_broadcast", "TELEGRAM_CHANNEL_RESTRICTED", "21:04:00", isNewEpisode = true)

        assertEquals(4, day.totalAttempts)
        assertEquals(3, day.totalEpisodes)
        assertEquals(3, day.byHour["15"])
        assertEquals(2, day.episodesByHour["15"])
        assertEquals(1, day.byHour["21"])
        assertEquals(3, day.byTarget["com.google.android.youtube"]?.count)
        assertEquals(2, day.byTarget["com.google.android.youtube"]?.episodes)

        val json = TelemetryAggregator.encodeBlockedAttemptsJson(day)
        assertTrue(json.contains("\"totalAttempts\": 4"))
        assertTrue(json.contains("\"totalEpisodes\": 3"))
        assertTrue(json.contains("\"com.google.android.youtube\""))
        assertFalse(json.contains("token=secret"))
    }

    @Test
    fun reconcilesL2UsageSessionsAndDetectsMismatches() {
        val l1 = listOf(
            TelemetrySessionRecord("org.telegram.messenger", 10_000L, 70_000L, 60L, afterUnlock = true, duringEmergency = false)
        )
        val spans = listOf(
            UsageSessionSpan("org.telegram.messenger", 10_500L, 69_500L),
            UsageSessionSpan("com.openai.chatgpt", 100_000L, 280_000L),
            UsageSessionSpan("com.kuro.lite", 300_000L, 360_000L)
        )
        val ignored = setOf("com.kuro.lite")
        val recovered = TelemetryAggregator.reconcileUsageSessions(l1, spans, ignored)
        assertEquals(1, recovered.size)
        assertEquals("com.openai.chatgpt", recovered[0].pkg)
        assertEquals("usagestats", recovered[0].source)
        assertEquals(180L, recovered[0].durationSec)

        val mismatches = TelemetryAggregator.detectReconcileMismatches(l1, spans, ignored)
        assertTrue(mismatches.containsKey("com.openai.chatgpt"))
        assertFalse(mismatches.containsKey("org.telegram.messenger"))
    }

    @Test
    fun buildsDailySummaryWithV3DerivedMetricsAndCoverage() {
        val blocked = TelemetryAggregator.recordBlockedAttempt(
            BlockedAttemptsDay("2026-12-09"),
            15,
            "com.google.android.youtube",
            "MANDATORY_BLOCKED",
            "15:01:02",
            isNewEpisode = true
        )
        val events = listOf(
            TelemetryEventRecord(1000L, "2026-12-09", "08:00:00", "alarm_ring_start", mapOf("slot" to "morning")),
            TelemetryEventRecord(2000L, "2026-12-09", "08:02:10", "alarm_dismissed", mapOf("slot" to "morning", "method" to "barcode_double", "ringDurationSec" to "130", "wrongAttempts" to "1")),
            TelemetryEventRecord(3000L, "2026-12-09", "09:00:00", "user_present"),
            TelemetryEventRecord(4000L, "2026-12-09", "14:00:00", "emergency_activated"),
            TelemetryEventRecord(5000L, "2026-12-09", "15:01:05", "post_block_action", mapOf("target" to "com.google.android.youtube", "nextPkg" to "org.telegram.messenger", "delaySec" to "3")),
            TelemetryEventRecord(5500L, "2026-12-09", "15:02:00", "notif_posted", mapOf("pkg" to "org.telegram.messenger")),
            TelemetryEventRecord(5600L, "2026-12-09", "15:02:10", "notif_removed", mapOf("pkg" to "org.telegram.messenger", "reason" to "clicked")),
            TelemetryEventRecord(6000L, "2026-12-09", "21:00:00", "night_activated"),
            TelemetryEventRecord(6500L, "2026-12-09", "22:10:00", "night_temp_brightness_override"),
            TelemetryEventRecord(7000L, "2026-12-09", "22:15:00", "dns_tamper"),
            TelemetryEventRecord(7100L, "2026-12-09", "22:16:00", "adb_state", mapOf("adb" to "1")),
            TelemetryEventRecord(7200L, "2026-12-09", "22:17:00", "download_started"),
            TelemetryEventRecord(7300L, "2026-12-09", "22:18:00", "payment_redirect")
        )
        val sessions = listOf(
            TelemetrySessionRecord("org.telegram.messenger", 3000L, 13000L, 10L, afterUnlock = true, duringEmergency = false, via = "notification", clicks = 5, scrolls = 12, longClicks = 1, textEdits = 2),
            TelemetrySessionRecord("com.spotify.music", 14000L, 134000L, 120L, afterUnlock = false, duringEmergency = true, via = "switch", clicks = 2, scrolls = 0),
            TelemetrySessionRecord("org.telegram.messenger", 136000L, 146000L, 10L, afterUnlock = false, duringEmergency = false, via = "switch")
        )
        val coverage = CollectorCoverageDay(
            date = "2026-12-09",
            activeMinutesByHour = mapOf("09" to setOf(0, 1, 2), "15" to setOf(1, 2)),
            l1Heartbeats = 5,
            l2Reconciles = 2,
            l3Heartbeats = 1
        )
        val summary = TelemetryAggregator.buildDailySummaryJson(
            date = "2026-12-09",
            updatedAtMs = 9999L,
            screenTimeMs = mapOf("org.telegram.messenger" to 600_000L, "com.openai.chatgpt" to 1_200_000L),
            blockedDay = blocked,
            events = events,
            sessions = sessions,
            browserVisits = listOf(BrowserVisitRecord("bank.gov.ua", 1000L, 46000L, 45L, path = "/pay")),
            zoneId = ZoneOffset.UTC,
            coverage = coverage
        )

        assertTrue(summary.contains("\"schemaVersion\": 3"))
        assertTrue(summary.contains("\"totalScreenTimeMin\": 30"))
        assertTrue(summary.contains("\"unlockCount\": 1"))
        assertTrue(summary.contains("\"blockedEpisodesTotal\": 1"))
        assertTrue(summary.contains("barcode_double:130s"))
        assertTrue(summary.contains("\"appsByHour\""))
        assertTrue(summary.contains("\"categoriesMin\""))
        assertTrue(summary.contains("\"checkingRatePct\": 66"))
        assertTrue(summary.contains("\"com.google.android.youtube -> org.telegram.messenger\": 1"))
        assertTrue(summary.contains("\"totalClicks\": 7"))
        assertTrue(summary.contains("\"totalLongClicks\": 1"))
        assertTrue(summary.contains("\"totalTextEdits\": 2"))
        assertTrue(summary.contains("\"postedTotal\": 1"))
        assertTrue(summary.contains("\"downloadsStarted\": 1"))
        assertTrue(summary.contains("\"paymentRedirects\": 1"))
        assertTrue(summary.contains("\"bank.gov.ua/pay\": 45"))
        assertTrue(summary.contains("\"adbDetected\": true"))
        assertTrue(summary.contains("\"circumventionScore\": 7"))
    }

    @Test
    fun roundTripsV3AndLegacyV1V2Records() {
        val legacyEvent = """{"ts":1796824000000,"date":"2026-12-09","time":"22:15:00","type":"user_present"}"""
        val parsedLegacyEvent = TelemetryAggregator.parseEventLine(legacyEvent)
        assertNotNull(parsedLegacyEvent)
        assertEquals("l1", parsedLegacyEvent!!.source)
        assertEquals(1, parsedLegacyEvent.schemaVersion)

        val legacySession = """{"pkg":"org.telegram.messenger","startMs":1000,"endMs":11000,"durationSec":10,"afterUnlock":true,"duringEmergency":false}"""
        val parsedLegacySession = TelemetryAggregator.parseSessionLine(legacySession)
        assertNotNull(parsedLegacySession)
        assertEquals(0, parsedLegacySession!!.clicks)

        val visit = BrowserVisitRecord(
            host = "bank.gov.ua",
            startMs = 1796850100000L,
            endMs = 1796850145000L,
            durationSec = 45L,
            isPdf = false,
            path = "/pay",
            title = "Pay",
            referrerHost = "t.me",
            navType = "incoming",
            fullUrl = "https://bank.gov.ua/pay?id=1"
        )
        val parsedVisit = TelemetryAggregator.parseBrowserVisitLine(TelemetryAggregator.encodeBrowserVisitLine(visit))
        assertEquals(visit, parsedVisit)

        val cov = CollectorCoverageDay("2026-12-09", mapOf("10" to setOf(1, 5, 9)), l1Heartbeats = 3, l2Reconciles = 1)
        val parsedCov = TelemetryAggregator.parseCoverageJson(TelemetryAggregator.encodeCoverageJson(cov))
        assertEquals(cov, parsedCov)

        val idxMap = mapOf("2026-12-09" to MonthlyIndexDay("2026-12-09", 100L, 400L, 20, 3, 2, 85, 80, "org.telegram.messenger", 2))
        val parsedIdx = TelemetryAggregator.parseMonthlyIndexJson(TelemetryAggregator.encodeMonthlyIndexJson("2026-12", idxMap))
        assertEquals(idxMap, parsedIdx)
    }
}
