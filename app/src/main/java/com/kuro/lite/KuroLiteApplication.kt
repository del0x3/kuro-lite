package com.kuro.lite

import android.app.Application
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.night.data.KuroNightController
import com.kuro.lite.feature.night.data.KuroNightScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler

class KuroLiteApplication : Application() {
    lateinit var container: KuroAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = KuroAppContainer(this)
        ToothbrushAlarmScheduler.rescheduleAll(this)
        KuroNightScheduler.rescheduleAll(this)
        KuroNightController.reconcileNow(this)
        TelemetryMaintenanceJobService.schedule(this)
        KuroTelemetry.runFullHealthSnapshot(this)
        KuroTelemetry.recordDeviceContextSnapshot(this, "app_start")
    }
}
