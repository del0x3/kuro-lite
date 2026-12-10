package com.kuro.lite.feature.ritual.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kuro.lite.feature.ritual.domain.RitualScheduleCalculator
import com.kuro.lite.feature.ritual.domain.RitualSlots

object ToothbrushAlarmScheduler {
    const val EXTRA_SLOT = "slot"
    const val EXTRA_LEAD_MINUTES = "lead_minutes"
    private const val REQ_MORNING = 1001
    private const val REQ_EVENING = 1002
    private const val REQ_TEST = 1003
    private const val REQ_MORNING_WARN_10 = 1101
    private const val REQ_MORNING_WARN_5 = 1102
    private const val REQ_EVENING_WARN_10 = 1201
    private const val REQ_EVENING_WARN_5 = 1202

    fun rescheduleAll(
        context: Context,
        targets: RitualAlarmTargets = RitualAlarmTargets()
    ) {
        val store = ToothbrushAlarmStore(context)
        val now = System.currentTimeMillis()
        val morningTriggerMs = RitualScheduleCalculator.computeNextTriggerMillis(
            store.morningHour,
            store.morningMinute,
            now,
            completedDate = store.morningCompletedDate
        )
        val eveningTriggerMs = RitualScheduleCalculator.computeNextTriggerMillis(
            store.eveningHour,
            store.eveningMinute,
            now,
            completedDate = store.eveningCompletedDate
        )

        scheduleSlot(
            context = context,
            requestCode = REQ_MORNING,
            slot = RitualSlots.SLOT_MORNING,
            triggerAtMs = morningTriggerMs,
            targets = targets
        )
        scheduleSlot(
            context = context,
            requestCode = REQ_EVENING,
            slot = RitualSlots.SLOT_EVENING,
            triggerAtMs = eveningTriggerMs,
            targets = targets
        )

        scheduleReminder(
            context = context,
            requestCode = REQ_MORNING_WARN_10,
            slot = RitualSlots.SLOT_MORNING,
            leadMinutes = 10,
            triggerAtMs = RitualScheduleCalculator.computeReminderTriggerMillis(morningTriggerMs, 10, now),
            targets = targets
        )
        scheduleReminder(
            context = context,
            requestCode = REQ_MORNING_WARN_5,
            slot = RitualSlots.SLOT_MORNING,
            leadMinutes = 5,
            triggerAtMs = RitualScheduleCalculator.computeReminderTriggerMillis(morningTriggerMs, 5, now),
            targets = targets
        )
        scheduleReminder(
            context = context,
            requestCode = REQ_EVENING_WARN_10,
            slot = RitualSlots.SLOT_EVENING,
            leadMinutes = 10,
            triggerAtMs = RitualScheduleCalculator.computeReminderTriggerMillis(eveningTriggerMs, 10, now),
            targets = targets
        )
        scheduleReminder(
            context = context,
            requestCode = REQ_EVENING_WARN_5,
            slot = RitualSlots.SLOT_EVENING,
            leadMinutes = 5,
            triggerAtMs = RitualScheduleCalculator.computeReminderTriggerMillis(eveningTriggerMs, 5, now),
            targets = targets
        )
    }

    fun scheduleTestAlarm(
        context: Context,
        delaySeconds: Int = 5,
        targets: RitualAlarmTargets = RitualAlarmTargets()
    ) {
        val triggerAtMs = System.currentTimeMillis() + delaySeconds.coerceAtLeast(1) * 1000L
        scheduleSlot(
            context = context,
            requestCode = REQ_TEST,
            slot = RitualSlots.SLOT_TEST,
            triggerAtMs = triggerAtMs,
            targets = targets
        )
    }

    private fun scheduleSlot(
        context: Context,
        requestCode: Int,
        slot: String,
        triggerAtMs: Long,
        targets: RitualAlarmTargets
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val receiverIntent = Intent().apply {
            setClassName(context, targets.receiverClassName)
            putExtra(EXTRA_SLOT, slot)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            requestCode,
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        alarmManager.cancel(operation)

        val showIntent = PendingIntent.getActivity(
            context,
            requestCode + 100,
            Intent().setClassName(context, targets.showActivityClassName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtMs, showIntent),
                operation
            )
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
        }
    }

    private fun scheduleReminder(
        context: Context,
        requestCode: Int,
        slot: String,
        leadMinutes: Int,
        triggerAtMs: Long?,
        targets: RitualAlarmTargets
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val receiverIntent = Intent().apply {
            setClassName(context, targets.reminderReceiverClassName)
            putExtra(EXTRA_SLOT, slot)
            putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            requestCode,
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        alarmManager.cancel(operation)
        if (triggerAtMs == null) return

        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
        }
    }
}
