package com.kuro.lite.feature.night.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

object NightSchedulePolicy {
    fun isWithinNightWindow(
        hour: Int,
        minute: Int,
        config: NightConfig = NightConfig()
    ): Boolean {
        val nowMin = hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
        val startMin = config.startHour.coerceIn(0, 23) * 60 + config.startMinute.coerceIn(0, 59)
        val endMin = config.endHour.coerceIn(0, 23) * 60 + config.endMinute.coerceIn(0, 59)

        return if (startMin > endMin) {
            nowMin >= startMin || nowMin < endMin
        } else if (startMin < endMin) {
            nowMin in startMin until endMin
        } else {
            false
        }
    }

    fun computeNextBoundaryMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        var candidate: ZonedDateTime = now
            .withHour(hour.coerceIn(0, 23))
            .withMinute(minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        if (!candidate.isAfter(now)) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    /** True when manual changes (auto-brightness on, or level above the night level) must be rolled back. */
    fun shouldRevertBrightness(
        brightnessMode: Int,
        brightness: Int,
        config: NightConfig = NightConfig()
    ): Boolean =
        brightnessMode != 0 || brightness > clampSafeNightBrightness(config.nightBrightness)

    fun clampSafeNightBrightness(value: Int): Int = value.coerceIn(1, 255)

    fun clampSafeExtraDimLevel(value: Int): Int = value.coerceIn(10, 85)
}
