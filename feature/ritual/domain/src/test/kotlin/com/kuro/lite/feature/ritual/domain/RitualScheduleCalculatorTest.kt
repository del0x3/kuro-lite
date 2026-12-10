package com.kuro.lite.feature.ritual.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RitualScheduleCalculatorTest {

    @Test
    fun schedulesSameDayWhenTargetIsInFuture() {
        val zone = ZoneId.of("Europe/Kyiv")
        val now = ZonedDateTime.of(2026, 12, 9, 9, 0, 0, 0, zone)
        val expected = ZonedDateTime.of(2026, 12, 9, 21, 0, 0, 0, zone)

        val actual = RitualScheduleCalculator.computeNextTriggerMillis(
            hour = 21,
            minute = 0,
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        assertEquals(expected.toInstant().toEpochMilli(), actual)
    }

    @Test
    fun rollsOverToNextDayWhenTargetAlreadyPassed() {
        val zone = ZoneId.of("Europe/Kyiv")
        val now = ZonedDateTime.of(2026, 12, 9, 21, 0, 0, 0, zone)
        val expected = ZonedDateTime.of(2026, 12, 10, 21, 0, 0, 0, zone)

        val actual = RitualScheduleCalculator.computeNextTriggerMillis(
            hour = 21,
            minute = 0,
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone
        )

        assertEquals(expected.toInstant().toEpochMilli(), actual)
    }

    @Test
    fun handlesMidnightCrossAndClampsOutOfRangeHoursOrMinutes() {
        val zone = ZoneId.of("Europe/Kyiv")
        val lateNight = ZonedDateTime.of(2026, 12, 9, 23, 59, 59, 0, zone)
        val expectedMorning = ZonedDateTime.of(2026, 12, 10, 0, 0, 0, 0, zone)

        assertEquals(
            expectedMorning.toInstant().toEpochMilli(),
            RitualScheduleCalculator.computeNextTriggerMillis(
                hour = -5,
                minute = -1,
                nowMillis = lateNight.toInstant().toEpochMilli(),
                zoneId = zone
            )
        )

        val exactClamped = ZonedDateTime.of(2026, 12, 10, 23, 59, 0, 0, zone)
        assertEquals(
            exactClamped.plusDays(1).toInstant().toEpochMilli(),
            RitualScheduleCalculator.computeNextTriggerMillis(
                hour = 99,
                minute = 99,
                nowMillis = exactClamped.toInstant().toEpochMilli(),
                zoneId = zone
            )
        )
    }

    @Test
    fun skipsTodayWhenAlreadyPreCompletedForDate() {
        val zone = ZoneId.of("Europe/Kyiv")
        val earlyMorning = ZonedDateTime.of(2026, 12, 10, 6, 30, 0, 0, zone)
        val tomorrow = ZonedDateTime.of(2026, 12, 11, 8, 0, 0, 0, zone)

        val next = RitualScheduleCalculator.computeNextTriggerMillis(
            hour = 8,
            minute = 0,
            nowMillis = earlyMorning.toInstant().toEpochMilli(),
            completedDate = "2026-12-10",
            zoneId = zone
        )
        assertEquals(tomorrow.toInstant().toEpochMilli(), next)

        val today = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone)
        val withYesterday = RitualScheduleCalculator.computeNextTriggerMillis(
            hour = 8,
            minute = 0,
            nowMillis = earlyMorning.toInstant().toEpochMilli(),
            completedDate = "2026-12-09",
            zoneId = zone
        )
        assertEquals(today.toInstant().toEpochMilli(), withYesterday)
    }

    @Test
    fun validatesPreCompleteWindowForMorningAndEvening() {
        val zone = ZoneId.of("Europe/Kyiv")
        val morning630 = ZonedDateTime.of(2026, 12, 10, 6, 30, 0, 0, zone).toInstant().toEpochMilli()
        val morning0259 = ZonedDateTime.of(2026, 12, 10, 2, 59, 0, 0, zone).toInstant().toEpochMilli()
        val morning0800 = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val evening1945 = ZonedDateTime.of(2026, 12, 10, 19, 45, 0, 0, zone).toInstant().toEpochMilli()
        val morning0945 = ZonedDateTime.of(2026, 12, 10, 9, 45, 0, 0, zone).toInstant().toEpochMilli()

        assertTrue(RitualScheduleCalculator.canPreCompleteSlot(8, 0, morning630, completedDate = null, zoneId = zone))
        assertFalse(RitualScheduleCalculator.canPreCompleteSlot(8, 0, morning630, completedDate = "2026-12-10", zoneId = zone))
        assertFalse(RitualScheduleCalculator.canPreCompleteSlot(8, 0, morning0259, completedDate = null, zoneId = zone))
        assertFalse(RitualScheduleCalculator.canPreCompleteSlot(8, 0, morning0800, completedDate = null, zoneId = zone))

        assertTrue(RitualScheduleCalculator.canPreCompleteSlot(21, 0, evening1945, completedDate = null, zoneId = zone))
        assertFalse(RitualScheduleCalculator.canPreCompleteSlot(21, 0, morning0945, completedDate = null, zoneId = zone))
    }

    @Test
    fun computesReminderTriggerMillisOnlyWhenInFuture() {
        val zone = ZoneId.of("Europe/Kyiv")
        val alarmAt0800 = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val at0740 = ZonedDateTime.of(2026, 12, 10, 7, 40, 0, 0, zone).toInstant().toEpochMilli()
        val at0753 = ZonedDateTime.of(2026, 12, 10, 7, 53, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(
            alarmAt0800 - 10 * 60_000L,
            RitualScheduleCalculator.computeReminderTriggerMillis(alarmAt0800, 10, at0740)
        )
        assertEquals(
            alarmAt0800 - 5 * 60_000L,
            RitualScheduleCalculator.computeReminderTriggerMillis(alarmAt0800, 5, at0740)
        )

        assertNull(RitualScheduleCalculator.computeReminderTriggerMillis(alarmAt0800, 10, at0753))
        assertEquals(
            alarmAt0800 - 5 * 60_000L,
            RitualScheduleCalculator.computeReminderTriggerMillis(alarmAt0800, 5, at0753)
        )
    }
}
