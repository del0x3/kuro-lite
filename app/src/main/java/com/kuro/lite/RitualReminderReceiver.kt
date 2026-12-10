package com.kuro.lite

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.ritual.data.RitualAlarmRuntimeState
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore
import com.kuro.lite.feature.ritual.domain.RitualSlots
import java.time.LocalDate
import java.util.Locale

class RitualReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?.takeIf { it == RitualSlots.SLOT_MORNING || it == RitualSlots.SLOT_EVENING }
            ?: return
        val leadMinutes = intent.getIntExtra(ToothbrushAlarmScheduler.EXTRA_LEAD_MINUTES, 5)

        val store = ToothbrushAlarmStore(context)
        val today = LocalDate.now().toString()
        if (store.isCompletedForDate(slot, today) || RitualAlarmRuntimeState.isRinging.value) {
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(manager)

        val hour = if (slot == RitualSlots.SLOT_MORNING) store.morningHour else store.eveningHour
        val minute = if (slot == RitualSlots.SLOT_MORNING) store.morningMinute else store.eveningMinute
        val timeStr = String.format(Locale.US, "%02d:%02d", hour, minute)

        val isMorning = slot == RitualSlots.SLOT_MORNING
        val title = if (leadMinutes >= 10) {
            "KURO · 10 минут до сирены"
        } else {
            "KURO · 5 минут до жёсткого аларма"
        }
        val body = when {
            isMorning && leadMinutes >= 10 ->
                "Утренний ритуал в $timeStr. Отсканируй сейчас — будильник не зазвонит."
            isMorning ->
                "Через 5 минут врублю утренний будильник на максимум. Нажми, чтобы отсканировать сейчас."
            leadMinutes >= 10 ->
                "Вечерний ритуал в $timeStr. Отсканируй пасту сейчас — будильник не зазвонит."
            else ->
                "Через 5 минут врублю вечерний будильник на максимум. Нажми, чтобы отсканировать сейчас."
        }

        val scanIntent = Intent(context, RitualPreScanActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, slot)
        }
        val scanPendingIntent = PendingIntent.getActivity(
            context,
            notificationIdForSlot(slot),
            scanIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(scanPendingIntent)
            .addAction(0, "Отсканировать сейчас", scanPendingIntent)
            .build()

        manager.notify(notificationIdForSlot(slot), notification)
        KuroTelemetry.logEvent(
            context,
            "ritual_warning_shown",
            mapOf("slot" to slot, "leadMinutes" to leadMinutes)
        )
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Напоминания о ритуале",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Предупреждения за 10 и 5 минут до будильника ритуала"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "kuro_ritual_warning"
        private const val NOTIF_ID_MORNING = 4201
        private const val NOTIF_ID_EVENING = 4202

        fun notificationIdForSlot(slot: String): Int =
            if (slot == RitualSlots.SLOT_MORNING) NOTIF_ID_MORNING else NOTIF_ID_EVENING

        fun cancelNotification(context: Context, slot: String) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.cancel(notificationIdForSlot(slot))
        }
    }
}
