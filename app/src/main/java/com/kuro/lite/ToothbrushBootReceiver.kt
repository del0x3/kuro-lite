package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.night.data.KuroNightController
import com.kuro.lite.feature.night.data.KuroNightScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore
import java.util.TimeZone

class ToothbrushBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        when (intent.action) {
            Intent.ACTION_TIME_CHANGED -> KuroTelemetry.logEvent(context, "time_changed", source = "l3")
            Intent.ACTION_TIMEZONE_CHANGED -> KuroTelemetry.logEvent(
                context,
                "timezone_changed",
                mapOf("tz" to TimeZone.getDefault().id),
                source = "l3"
            )
            Intent.ACTION_BOOT_COMPLETED -> {
                KuroTelemetry.logEvent(context, "device_boot", source = "l3")
                if (context.packageManager.isSafeMode) {
                    KuroTelemetry.logEvent(context, "safe_mode_boot", source = "l3")
                }
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> KuroTelemetry.logEvent(context, "package_replaced", source = "l3")
        }

        ToothbrushAlarmScheduler.rescheduleAll(context)
        KuroNightScheduler.rescheduleAll(context)
        KuroNightController.reconcileOnBoot(context)
        TelemetryMaintenanceJobService.schedule(context)
        KuroTelemetry.recordCollectorState(context, "l3", true, intent.action ?: "boot")

        val activeSlot = ToothbrushAlarmStore(context).activeAlarmSlot
        if (activeSlot != null) {
            KuroTelemetry.logEvent(context, "alarm_reboot_resumed", mapOf("slot" to activeSlot))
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
