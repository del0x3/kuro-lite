package com.kuro.lite

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.kuro.lite.core.telemetry.KuroTelemetry
import java.util.concurrent.Executors

class TelemetryMaintenanceJobService : JobService() {
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kuro-telemetry-l3").apply { isDaemon = true }
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        worker.execute {
            try {
                KuroTelemetry.recordCollectorHeartbeat(applicationContext, "l3")
                KuroTelemetry.recordDeviceContextSnapshot(applicationContext, "l3")
                KuroTelemetry.runFullHealthSnapshot(applicationContext, force = false)
                KuroTelemetry.captureScreenTimeAndSummaryIfDue(applicationContext, force = true)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        const val JOB_ID = 4101
        private const val INTERVAL_MS = 15L * 60L * 1000L

        fun schedule(context: Context) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(app, TelemetryMaintenanceJobService::class.java)
            )
                .setPeriodic(INTERVAL_MS)
                .setPersisted(true)
                .build()
            scheduler.schedule(info)
        }
    }
}
