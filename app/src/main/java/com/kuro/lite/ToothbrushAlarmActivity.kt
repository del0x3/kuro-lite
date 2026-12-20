package com.kuro.lite

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import com.kuro.lite.core.designsystem.theme.KuroTheme
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.core.telemetry.TelemetryAggregator
import com.kuro.lite.feature.ritual.data.RitualAlarmRuntimeState
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.domain.RitualSlots
import com.kuro.lite.feature.ritual.ui.AlarmRingingScreen
import java.time.LocalDate
import java.util.Locale

class ToothbrushAlarmActivity : ComponentActivity() {
    private var dismissed = false
    private var activeSlot: String = RitualSlots.SLOT_EVENING
    private var startedAtMs: Long = 0L
    private var wrongAttempts: Int = 0
    private var plannedTime: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Locked while alarm is ringing
            }
        })

        val store = (application as KuroLiteApplication).container.toothbrushAlarmStore
        val slot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?: RitualAlarmRuntimeState.activeSlot.value
            ?: store.activeAlarmSlot
            ?: RitualSlots.SLOT_EVENING
        activeSlot = slot
        startedAtMs = System.currentTimeMillis()
        val pHour = if (slot == RitualSlots.SLOT_MORNING) store.morningHour else store.eveningHour
        val pMin = if (slot == RitualSlots.SLOT_MORNING) store.morningMinute else store.eveningMinute
        plannedTime = String.format(Locale.US, "%02d:%02d", pHour, pMin)
        KuroTelemetry.logEvent(
            this,
            "ritual_started",
            mapOf("slot" to slot, "mode" to "alarm", "plannedTime" to plannedTime),
            source = "ritual"
        )
        RitualReminderReceiver.cancelNotification(this, slot)

        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        setContent {
            val requirements = remember(slot) { store.requiredBarcodesForSlot(slot) }
            KuroTheme {
                AlarmRingingScreen(
                    slot = slot,
                    requirements = requirements,
                    hasCamera = hasCamera,
                    isDismissed = { dismissed },
                    onBindFirstPaste = { code -> store.pasteBarcode = code },
                    onScanEvent = { ev ->
                        if (ev in setOf("alarm_wrong_barcode", "alarm_duplicate_barcode", "alarm_math_wrong")) {
                            wrongAttempts++
                        }
                        val latencySec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
                        KuroTelemetry.logEvent(
                            this@ToothbrushAlarmActivity,
                            ev,
                            mapOf("slot" to slot, "latencySec" to latencySec),
                            source = "ritual"
                        )
                    },
                    onDismiss = ::dismissAlarm
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun dismissAlarm(method: String) {
        if (dismissed) return
        dismissed = true
        val completedAtMs = System.currentTimeMillis()
        val store = (application as KuroLiteApplication).container.toothbrushAlarmStore
        val hashes = store.requiredBarcodesForSlot(activeSlot)
            .joinToString(",") { TelemetryAggregator.hashShort(it.value) }
        if (activeSlot == RitualSlots.SLOT_MORNING || activeSlot == RitualSlots.SLOT_EVENING) {
            store.markCompletedForDate(activeSlot, LocalDate.now().toString())
            ToothbrushAlarmScheduler.rescheduleAll(this)
        }
        val stopIntent = Intent(this, ToothbrushAlarmService::class.java).apply {
            action = ToothbrushAlarmService.ACTION_STOP
            putExtra(ToothbrushAlarmService.EXTRA_DISMISS_METHOD, method)
            putExtra(ToothbrushAlarmService.EXTRA_STARTED_AT_MS, startedAtMs)
            putExtra(ToothbrushAlarmService.EXTRA_COMPLETED_AT_MS, completedAtMs)
            putExtra(ToothbrushAlarmService.EXTRA_WRONG_ATTEMPTS, wrongAttempts)
            putExtra(ToothbrushAlarmService.EXTRA_PLANNED_TIME, plannedTime)
            putExtra(ToothbrushAlarmService.EXTRA_BARCODE_HASHES, hashes)
        }
        startService(stopIntent)
        Toast.makeText(this, "Отлично! Вперёд к умывальнику \uD83E\uDEA5", Toast.LENGTH_SHORT).show()
        finish()
    }
}
