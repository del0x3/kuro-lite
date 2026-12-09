package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore
import com.kuro.lite.feature.ritual.domain.RitualSlots

class ToothbrushAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?: RitualSlots.SLOT_EVENING

        if (slot != RitualSlots.SLOT_TEST) {
            ToothbrushAlarmScheduler.rescheduleAll(context)
        }

        val store = ToothbrushAlarmStore(context)
        store.activeAlarmSlot = slot

        val serviceIntent = Intent(context, ToothbrushAlarmService::class.java).apply {
            action = ToothbrushAlarmService.ACTION_START
            putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, slot)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
