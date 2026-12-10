package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore
import com.kuro.lite.feature.ritual.domain.RitualSlots
import java.time.LocalDate

class ToothbrushAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?: RitualSlots.SLOT_EVENING

        val store = ToothbrushAlarmStore(context)
        val today = LocalDate.now().toString()
        if (slot != RitualSlots.SLOT_TEST && store.isCompletedForDate(slot, today)) {
            ToothbrushAlarmScheduler.rescheduleAll(context)
            KuroTelemetry.logEvent(
                context,
                "alarm_skipped_precompleted",
                mapOf("slot" to slot, "date" to today)
            )
            return
        }

        if (slot != RitualSlots.SLOT_TEST) {
            ToothbrushAlarmScheduler.rescheduleAll(context)
        }

        store.activeAlarmSlot = slot

        val serviceIntent = Intent(context, ToothbrushAlarmService::class.java).apply {
            action = ToothbrushAlarmService.ACTION_START
            putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, slot)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
