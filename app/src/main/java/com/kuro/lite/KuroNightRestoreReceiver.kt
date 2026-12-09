package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.widget.Toast
import com.kuro.lite.feature.network.data.KuroNetworkController
import com.kuro.lite.feature.night.data.KuroNightController

class KuroNightRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable) {
            when (intent.action) {
                ACTION_DEBUG_ACTIVATE_NIGHT -> {
                    KuroNightController.activateNight(context, trigger = "debug_test")
                    return
                }
                ACTION_DEBUG_SIMULATE_CAPTIVE_PORTAL -> {
                    KuroNetworkController.simulateCaptivePortalForDebugTest(context)
                    return
                }
                ACTION_DEBUG_RECONCILE_NETWORK -> {
                    KuroNetworkController.reconcileNow(context, forceProbe = true)
                    return
                }
            }
        }
        KuroNightController.restoreDay(context, trigger = "owner_adb")
        Toast.makeText(context, "KURO Night: дисплей восстановлен", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_DEBUG_ACTIVATE_NIGHT = "com.kuro.lite.action.DEBUG_ACTIVATE_NIGHT"
        const val ACTION_DEBUG_SIMULATE_CAPTIVE_PORTAL = "com.kuro.lite.action.DEBUG_SIMULATE_CAPTIVE_PORTAL"
        const val ACTION_DEBUG_RECONCILE_NETWORK = "com.kuro.lite.action.DEBUG_RECONCILE_NETWORK"
    }
}
