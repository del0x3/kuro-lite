package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kuro.lite.feature.night.data.KuroNightController
import com.kuro.lite.feature.night.data.KuroNightScheduler

class KuroNightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            KuroNightScheduler.ACTION_ACTIVATE_NIGHT -> {
                KuroNightController.activateNight(context, trigger = "schedule")
            }
            KuroNightScheduler.ACTION_RESTORE_DAY -> {
                KuroNightController.restoreDay(context, trigger = "schedule")
            }
        }
        KuroNightScheduler.rescheduleAll(context)
    }
}
