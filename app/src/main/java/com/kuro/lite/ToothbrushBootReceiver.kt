package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore

class ToothbrushBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        ToothbrushAlarmScheduler.rescheduleAll(context)

        val activeSlot = ToothbrushAlarmStore(context).activeAlarmSlot
        if (activeSlot != null) {
            val serviceIntent = Intent(context, ToothbrushAlarmService::class.java).apply {
                action = ToothbrushAlarmService.ACTION_START
                putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, activeSlot)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
            } catch (_: Exception) {
            }
        }
    }
}
