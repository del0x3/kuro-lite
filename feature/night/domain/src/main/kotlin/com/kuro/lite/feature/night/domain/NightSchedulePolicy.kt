package com.kuro.lite.feature.night.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class NightAction { NONE, ACTIVATE, RESTORE }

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

    /**
     * Self-heals missed alarms. Out of window but still active -> RESTORE.
     * In window, inactive and not yet activated in this window -> ACTIVATE
     * (an owner reset after activation is respected until the next window).
     */
    fun reconcileAction(
        nowMillis: Long,
        isActive: Boolean,
        lastActivatedAtMs: Long,
        config: NightConfig = NightConfig(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): NightAction {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        if (!isWithinNightWindow(now.hour, now.minute, config)) {
            return if (isActive) NightAction.RESTORE else NightAction.NONE
        }
        if (isActive) return NightAction.NONE
        var windowStart = now
            .withHour(config.startHour.coerceIn(0, 23))
            .withMinute(config.startMinute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        if (windowStart.isAfter(now)) windowStart = windowStart.minusDays(1)
        // A timestamp from the future (clock rolled back) must not suppress activation.
        val lastActivated = if (lastActivatedAtMs > nowMillis) 0L else lastActivatedAtMs
        return if (lastActivated < windowStart.toInstant().toEpochMilli()) NightAction.ACTIVATE else NightAction.NONE
    }

    fun clampSafeNightBrightness(value: Int): Int = value.coerceIn(1, 255)

    fun clampSafeExtraDimLevel(value: Int): Int = value.coerceIn(10, 85)
}
