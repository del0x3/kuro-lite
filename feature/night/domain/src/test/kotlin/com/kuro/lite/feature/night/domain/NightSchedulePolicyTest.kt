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

    private val zone = ZoneId.of("Europe/Kyiv")
    private fun at(day: Int, h: Int, m: Int) =
        ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun reconcileRestoresWhenDayStartedButNightStillActive() {
        assertEquals(NightAction.RESTORE, NightSchedulePolicy.reconcileAction(at(20, 8, 1), true, at(19, 21, 0), zoneId = zone))
        assertEquals(NightAction.NONE, NightSchedulePolicy.reconcileAction(at(20, 12, 0), false, at(19, 21, 0), zoneId = zone))
    }

    @Test
    fun reconcileActivatesMissedNightOnlyOncePerWindow() {
        assertEquals(NightAction.ACTIVATE, NightSchedulePolicy.reconcileAction(at(19, 22, 0), false, at(18, 21, 0), zoneId = zone))
        assertEquals(NightAction.ACTIVATE, NightSchedulePolicy.reconcileAction(at(20, 3, 0), false, at(18, 21, 0), zoneId = zone))
        assertEquals(NightAction.NONE, NightSchedulePolicy.reconcileAction(at(20, 3, 0), false, at(19, 21, 5), zoneId = zone))
        assertEquals(NightAction.NONE, NightSchedulePolicy.reconcileAction(at(19, 22, 0), true, at(19, 21, 0), zoneId = zone))
    }

    @Test
    fun reconcileKeepsOwnerResetWithRealDeviceValues() {
        val action = NightSchedulePolicy.reconcileAction(
            nowMillis = 1797714091116L,
            isActive = false,
            lastActivatedAtMs = 1797714077071L,
            zoneId = ZoneId.of("Europe/Kiev")
        )
        assertEquals(NightAction.NONE, action)
    }

    @Test
    fun reconcileIgnoresActivationTimestampFromTheFuture() {
        assertEquals(
            NightAction.ACTIVATE,
            NightSchedulePolicy.reconcileAction(at(19, 22, 0), false, at(25, 22, 0), zoneId = zone)
        )
    }
}
