package com.kuro.lite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.ritual.data.RitualAlarmRuntimeState
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore
import com.kuro.lite.feature.ritual.domain.RitualSlots

class ToothbrushAlarmService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ringStartedAtMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val slot = RitualAlarmRuntimeState.activeSlot.value ?: ToothbrushAlarmStore(this).activeAlarmSlot
            val method = intent.getStringExtra(EXTRA_DISMISS_METHOD) ?: "stop_action"
            val durationSec = if (ringStartedAtMs > 0L) {
                ((System.currentTimeMillis() - ringStartedAtMs) / 1000L).coerceAtLeast(0L)
            } else {
                0L
            }
            val startedAtMs = intent.getLongExtra(EXTRA_STARTED_AT_MS, ringStartedAtMs)
            val completedAtMs = intent.getLongExtra(EXTRA_COMPLETED_AT_MS, System.currentTimeMillis())
            val wrongAttempts = intent.getIntExtra(EXTRA_WRONG_ATTEMPTS, 0)
            val plannedTime = intent.getStringExtra(EXTRA_PLANNED_TIME).orEmpty()
            val barcodeHashes = intent.getStringExtra(EXTRA_BARCODE_HASHES).orEmpty()
            KuroTelemetry.logEvent(
                this,
                "alarm_dismissed",
                mapOf(
                    "slot" to slot,
                    "method" to method,
                    "ringDurationSec" to durationSec,
                    "startedAt" to startedAtMs,
                    "completedAt" to completedAtMs,
                    "wrongAttempts" to wrongAttempts,
                    "plannedTime" to plannedTime,
                    "barcodeHashes" to barcodeHashes
                ),
                source = "ritual"
            )
            KuroTelemetry.captureScreenTimeAndSummaryIfDue(this, force = true)
            stopAlarmAndSelf()
            return START_NOT_STICKY
        }

        val slot = intent?.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?: ToothbrushAlarmStore(this).activeAlarmSlot
            ?: RitualSlots.SLOT_EVENING

        if (ringStartedAtMs == 0L) {
            ringStartedAtMs = System.currentTimeMillis()
            KuroTelemetry.logEvent(this, "alarm_ring_start", mapOf("slot" to slot))
            KuroTelemetry.captureScreenTimeAndSummaryIfDue(this, force = true)
        }
        startAlarm(slot)
        return START_STICKY
    }

    private fun startAlarm(slot: String) {
        RitualAlarmRuntimeState.markRinging(slot)
        ToothbrushAlarmStore(this).activeAlarmSlot = slot

        ensureNotificationChannel()
        val activityIntent = Intent(this, ToothbrushAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, slot)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            2001,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = when (slot) {
            RitualSlots.SLOT_MORNING -> "Утренний подъём — пора чистить зубы"
            RitualSlots.SLOT_TEST -> "Тестовый звонок — отсканируй пасту"
            else -> "Вечерний якорь — пора чистить зубы"
        }

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("KURO: ВРЕМЯ ЧИСТИТЬ ЗУБЫ")
            .setContentText(subtitle)
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        startAudio()
        startVibration()

        try {
            startActivity(activityIntent)
        } catch (_: Exception) {
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "KURO Зубной будильник",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Звонок будильника до сканирования штрихкода зубной пасты"
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuro:toothbrush_alarm").apply {
            acquire(15 * 60 * 1000L)
        }
    }

    private fun startAudio() {
        if (mediaPlayer != null) return
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            val targetVol = maxOf(currentVol, (maxVol * 0.75f).toInt().coerceAtLeast(1))
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
        } catch (_: Exception) {
        }

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return

        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@ToothbrushAlarmService, alarmUri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    private fun startVibration() {
        if (vibrator != null) return
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = vib
        try {
            vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 600L, 400L), 0))
        } catch (_: Exception) {
        }
    }

    private fun stopAlarmAndSelf() {
        ToothbrushAlarmStore(this).activeAlarmSlot = null
        RitualAlarmRuntimeState.markStopped()
        releaseHardware()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseHardware() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        mediaPlayer?.release()
        mediaPlayer = null

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null

        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        RitualAlarmRuntimeState.markStopped()
        releaseHardware()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.kuro.lite.action.TOOTHBRUSH_ALARM_START"
        const val ACTION_STOP = "com.kuro.lite.action.TOOTHBRUSH_ALARM_STOP"
        const val EXTRA_DISMISS_METHOD = "dismiss_method"
        const val EXTRA_STARTED_AT_MS = "started_at_ms"
        const val EXTRA_COMPLETED_AT_MS = "completed_at_ms"
        const val EXTRA_WRONG_ATTEMPTS = "wrong_attempts"
        const val EXTRA_PLANNED_TIME = "planned_time"
        const val EXTRA_BARCODE_HASHES = "barcode_hashes"
        private const val CHANNEL_ID = "kuro_toothbrush_alarm"
        private const val NOTIFICATION_ID = 2001
    }
}
