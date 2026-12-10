package com.kuro.lite.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class TelemetryAggregatorTest {

    @Test
    fun sanitizesHostWithoutLeakingQueriesOrCredentials() {
        assertEquals(
            "pornhub.com",
            TelemetryAggregator.sanitizeHost("https://user:pass@PornHub.com/video/123?token=secret")
        )
        assertEquals(
            "example.org",
            TelemetryAggregator.sanitizeHost("http://example.org:8080/path?q=test")
        )
        assertEquals("unknown", TelemetryAggregator.sanitizeHost("   "))
    }

    @Test
    fun aggregatesHourlyAndPerTargetBlockedAttempts() {
        var day = BlockedAttemptsDay(date = "2026-12-09")
        day = TelemetryAggregator.recordBlockedAttempt(day, 15, "com.google.android.youtube", "MANDATORY_BLOCKED", "15:01:02")
        day = TelemetryAggregator.recordBlockedAttempt(day, 15, "com.google.android.youtube", "MANDATORY_BLOCKED", "15:10:44")
        day = TelemetryAggregator.recordBlockedAttempt(day, 21, "telegram_broadcast", "TELEGRAM_CHANNEL_RESTRICTED", "21:04:00")

        assertEquals(3, day.totalAttempts)
        assertEquals(2, day.byHour["15"])
        assertEquals(1, day.byHour["21"])
        assertEquals(2, day.byTarget["com.google.android.youtube"]?.count)
        assertEquals(listOf("15:01:02", "15:10:44"), day.byTarget["com.google.android.youtube"]?.times)

        val json = TelemetryAggregator.encodeBlockedAttemptsJson(day)
        assertTrue(json.contains("\"totalAttempts\": 3"))
        assertTrue(json.contains("\"15\": 2"))
        assertTrue(json.contains("\"com.google.android.youtube\""))
        assertFalse(json.contains("token=secret"))
    }

    @Test
    fun buildsDailySummaryWithUnlocksAlarmsEmergencyNightAndTamperFlags() {
        val blocked = TelemetryAggregator.recordBlockedAttempt(
            BlockedAttemptsDay("2026-12-09"),
            15,
            "com.google.android.youtube",
            "MANDATORY_BLOCKED",
            "15:01:02"
        )
        val events = listOf(
            TelemetryEventRecord(1000L, "2026-12-09", "08:00:00", "alarm_ring_start", mapOf("slot" to "morning")),
            TelemetryEventRecord(2000L, "2026-12-09", "08:02:10", "alarm_dismissed", mapOf("method" to "barcode_double", "ringDurationSec" to "130")),
            TelemetryEventRecord(3000L, "2026-12-09", "09:00:00", "user_present"),
            TelemetryEventRecord(4000L, "2026-12-09", "14:00:00", "emergency_activated"),
            TelemetryEventRecord(5000L, "2026-12-09", "21:00:00", "night_activated"),
            TelemetryEventRecord(6000L, "2026-12-09", "22:10:00", "night_temp_brightness_override"),
            TelemetryEventRecord(7000L, "2026-12-09", "22:15:00", "dns_tamper")
        )
        val sessions = listOf(
            TelemetrySessionRecord("org.telegram.messenger", 3000L, 63000L, 60L, afterUnlock = true, duringEmergency = false),
            TelemetrySessionRecord("com.spotify.music", 4000L, 124000L, 120L, afterUnlock = false, duringEmergency = true)
        )
        val summary = TelemetryAggregator.buildDailySummaryJson(
            date = "2026-12-09",
            updatedAtMs = 9999L,
            screenTimeMs = mapOf("org.telegram.messenger" to 600_000L, "com.openai.chatgpt" to 1_200_000L),
            blockedDay = blocked,
            events = events,
            sessions = sessions
        )

        assertTrue(summary.contains("\"totalScreenTimeMin\": 30"))
        assertTrue(summary.contains("\"unlockCount\": 1"))
        assertTrue(summary.contains("\"blockedAttemptsTotal\": 1"))
        assertTrue(summary.contains("barcode_double:130s"))
        assertTrue(summary.contains("com.spotify.music"))
        assertTrue(summary.contains("\"activations\": 1"))
        assertTrue(summary.contains("\"tempBrightnessOverrides\": 1"))
        assertTrue(summary.contains("\"tamperCount\": 1"))
        assertTrue(summary.contains("\"dns_tamper\": 1"))
        assertTrue(summary.contains("\"unlocksByHour\""))
        assertTrue(summary.contains("\"sessionsStats\""))
    }

    @Test
    fun roundTripsJsonAndJsonlForDiskHydrationAndDeepMetrics() {
        val event = TelemetryEventRecord(
            ts = 1796824000000L,
            date = "2026-12-09",
            time = "22:15:00",
            type = "impulse_burst",
            detail = mapOf("target" to "com.google.android.youtube", "countIn60s" to "3")
        )
        val parsedEvent = TelemetryAggregator.parseEventLine(TelemetryAggregator.encodeEventLine(event))
        assertEquals(event, parsedEvent)

        val session = TelemetrySessionRecord(
            pkg = "org.telegram.messenger",
            startMs = 1796850000000L, // 2026-12-09T21:00:00Z
            endMs = 1796850010000L,
            durationSec = 10L,
            afterUnlock = true,
            duringEmergency = false
        )
        val parsedSession = TelemetryAggregator.parseSessionLine(TelemetryAggregator.encodeSessionLine(session))
        assertEquals(session, parsedSession)

        var blocked = BlockedAttemptsDay("2026-12-09")
        blocked = TelemetryAggregator.recordBlockedAttempt(blocked, 22, "com.google.android.youtube", "MANDATORY_BLOCKED", "22:01:00")
        val parsedBlocked = TelemetryAggregator.parseBlockedAttemptsJson(TelemetryAggregator.encodeBlockedAttemptsJson(blocked))
        assertNotNull(parsedBlocked)
        assertEquals(1, parsedBlocked!!.totalAttempts)
        assertEquals(1, parsedBlocked.byHour["22"])

        val screenMap = mapOf("org.telegram.messenger" to 120_000L, "com.kuro.lite" to 60_000L)
        val parsedScreen = TelemetryAggregator.parseScreenTimeJson(
            TelemetryAggregator.encodeScreenTimeJson("2026-12-09", 999L, screenMap)
        )
        assertEquals(screenMap, parsedScreen)

        val visit = BrowserVisitRecord(
            host = "bank.gov.ua",
            startMs = 1796850100000L,
            endMs = 1796850145000L,
            durationSec = 45L,
            isPdf = false
        )
        val parsedVisit = TelemetryAggregator.parseBrowserVisitLine(TelemetryAggregator.encodeBrowserVisitLine(visit))
        assertEquals(visit, parsedVisit)

        val summary = TelemetryAggregator.buildDailySummaryJson(
            date = "2026-12-09",
            updatedAtMs = 9999L,
            screenTimeMs = parsedScreen,
            blockedDay = parsedBlocked,
            events = listOf(event),
            sessions = listOf(session),
            browserVisits = listOf(visit),
            zoneId = ZoneOffset.UTC
        )
        assertTrue(summary.contains("\"impulseBursts\": 1"))
        assertTrue(summary.contains("\"shortUnder15s\": 1"))
        assertTrue(summary.contains("\"blockedAttempts\": 1"))
        assertTrue(summary.contains("\"preCompletions\": 0"))
        assertTrue(summary.contains("\"realActiveScreenTimeMin\": 0"))
        assertTrue(summary.contains("\"totalSiteTimeSec\": 45"))
        assertTrue(summary.contains("\"bank.gov.ua\": 45"))
    }
}
