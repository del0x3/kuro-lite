package com.kuro.lite

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.kuro.lite.feature.guard.data.RemovalCooldownStore
import com.kuro.lite.feature.guard.domain.RemovalDecision

class OwnerRemovalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = RemovalCooldownStore(context)
        if (intent.getBooleanExtra("cancel", false)) {
            store.cancelRequest()
            showStatus(context, "KURO Lite: запрос на снятие отменён")
            return
        }

        when (val decision = store.handleRemovalRequest()) {
            RemovalDecision.Approved -> {
                val manager = context.getSystemService(DevicePolicyManager::class.java)
                val admin = ComponentName(context, KuroDeviceAdminReceiver::class.java)
                if (manager.isAdminActive(admin)) {
                    manager.removeActiveAdmin(admin)
                }
                showStatus(context, "KURO Lite: права администратора сняты")
            }
            is RemovalDecision.Requested -> {
                showStatus(context, "KURO Lite: запрос принят. Повторите через 24 ч.")
            }
            is RemovalDecision.Waiting -> {
                showStatus(
                    context,
                    "KURO Lite: снятие заблокировано (осталось ${store.formatRemaining(decision.remainingMs)})"
                )
            }
        }
    }

    private fun showStatus(context: Context, message: String) {
        Log.i("KuroRemoval", message)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
