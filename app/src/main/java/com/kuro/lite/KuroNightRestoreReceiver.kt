package com.kuro.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.kuro.lite.feature.night.data.KuroNightController

class KuroNightRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        KuroNightController.restoreDay(context, trigger = "owner_adb")
        Toast.makeText(context, "KURO Night: дисплей восстановлен", Toast.LENGTH_SHORT).show()
    }
}
