package com.kuro.lite

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class KuroDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Отключение защиты позволяет удалить KURO Lite."

    companion object {
        fun getComponentName(context: Context): ComponentName =
            ComponentName(context, KuroDeviceAdminReceiver::class.java)
    }
}
