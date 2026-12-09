package com.kuro.lite.feature.night.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kuro.lite.feature.night.domain.NightConfig
import com.kuro.lite.feature.night.domain.NightSchedulePolicy

object KuroNightScheduler {
    const val ACTION_ACTIVATE_NIGHT = "com.kuro.lite.action.NIGHT_ACTIVATE"
    const val ACTION_RESTORE_DAY = "com.kuro.lite.action.NIGHT_RESTORE"
    private const val RECEIVER_CLASS = "com.kuro.lite.KuroNightReceiver"
    private const val REQ_ACTIVATE = 2101
    private const val REQ_RESTORE = 2102

    fun rescheduleAll(
        context: Context,
        config: NightConfig = NightConfig(),
        receiverClassName: String = RECEIVER_CLASS
    ) {
        val now = System.currentTimeMillis()
        scheduleExact(
            context = context,
            requestCode = REQ_ACTIVATE,
            action = ACTION_ACTIVATE_NIGHT,
            triggerAtMs = NightSchedulePolicy.computeNextBoundaryMillis(config.startHour, config.startMinute, now),
            receiverClassName = receiverClassName
        )
        scheduleExact(
            context = context,
            requestCode = REQ_RESTORE,
            action = ACTION_RESTORE_DAY,
            triggerAtMs = NightSchedulePolicy.computeNextBoundaryMillis(config.endHour, config.endMinute, now),
            receiverClassName = receiverClassName
        )
    }

    private fun scheduleExact(
        context: Context,
        requestCode: Int,
        action: String,
        triggerAtMs: Long,
        receiverClassName: String
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(action).apply {
            setClassName(context, receiverClassName)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(operation)
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
        }
    }
}
