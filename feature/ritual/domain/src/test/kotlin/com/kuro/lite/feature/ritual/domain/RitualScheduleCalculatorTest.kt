package com.kuro.lite.feature.ritual.domain

import org.junit.Assert.assertEquals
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
}
