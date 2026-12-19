package com.kuro.lite.feature.night.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NightSchedulePolicyTest {

    @Test
    fun evaluatesOvernightWindowBoundariesAccurately() {
        val cfg = NightConfig(startHour = 21, startMinute = 0, endHour = 8, endMinute = 0)
        assertFalse(NightSchedulePolicy.isWithinNightWindow(20, 59, cfg))
        assertTrue(NightSchedulePolicy.isWithinNightWindow(21, 0, cfg))
        assertTrue(NightSchedulePolicy.isWithinNightWindow(23, 59, cfg))
        assertTrue(NightSchedulePolicy.isWithinNightWindow(0, 0, cfg))
        assertTrue(NightSchedulePolicy.isWithinNightWindow(7, 59, cfg))
        assertFalse(NightSchedulePolicy.isWithinNightWindow(8, 0, cfg))
        assertFalse(NightSchedulePolicy.isWithinNightWindow(14, 30, cfg))
    }

    @Test
    fun computesNextBoundaryAndClampsSafeDisplayLevels() {
        val zone = ZoneId.of("Europe/Kyiv")
        val beforeNight = ZonedDateTime.of(2026, 12, 9, 20, 30, 0, 0, zone)
        val expectedTonight = ZonedDateTime.of(2026, 12, 9, 21, 0, 0, 0, zone)
        assertEquals(
            expectedTonight.toInstant().toEpochMilli(),
            NightSchedulePolicy.computeNextBoundaryMillis(21, 0, beforeNight.toInstant().toEpochMilli(), zone)
        )

        val afterNightStart = ZonedDateTime.of(2026, 12, 9, 21, 0, 0, 0, zone)
        val expectedTomorrow = ZonedDateTime.of(2026, 12, 10, 21, 0, 0, 0, zone)
        assertEquals(
            expectedTomorrow.toInstant().toEpochMilli(),
            NightSchedulePolicy.computeNextBoundaryMillis(21, 0, afterNightStart.toInstant().toEpochMilli(), zone)
        )

        assertEquals(1, NightSchedulePolicy.clampSafeNightBrightness(0))
        assertEquals(1, NightSchedulePolicy.clampSafeNightBrightness(-10))
        assertEquals(85, NightSchedulePolicy.clampSafeExtraDimLevel(100))
        assertEquals(10, NightSchedulePolicy.clampSafeExtraDimLevel(0))
    }

    @Test
    fun revertsManualBrightnessRaiseAndAutoBrightnessDuringNight() {
        val cfg = NightConfig(nightBrightness = 1)
        assertFalse(NightSchedulePolicy.shouldRevertBrightness(0, 1, cfg))
        assertTrue(NightSchedulePolicy.shouldRevertBrightness(0, 200, cfg))
        assertTrue(NightSchedulePolicy.shouldRevertBrightness(0, 2, cfg))
        assertTrue(NightSchedulePolicy.shouldRevertBrightness(1, 1, cfg))
    }
}
