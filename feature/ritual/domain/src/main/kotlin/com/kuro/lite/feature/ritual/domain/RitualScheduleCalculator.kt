package com.kuro.lite.feature.ritual.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

object RitualScheduleCalculator {
    const val PRE_COMPLETE_WINDOW_MINUTES = 300L

    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        completedDate: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        var candidate: ZonedDateTime = now
            .withHour(hour.coerceIn(0, 23))
            .withMinute(minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        if (!candidate.isAfter(now) || completedDate == candidate.toLocalDate().toString()) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    fun canPreCompleteSlot(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        completedDate: String?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val todayStr = now.toLocalDate().toString()
        if (completedDate == todayStr) return false

        val target = now
            .withHour(hour.coerceIn(0, 23))
            .withMinute(minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        val windowStart = target.minusMinutes(PRE_COMPLETE_WINDOW_MINUTES)
        return now.isBefore(target) && !now.isBefore(windowStart)
    }
}
