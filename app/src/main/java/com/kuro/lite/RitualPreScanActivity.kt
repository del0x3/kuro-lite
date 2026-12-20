package com.kuro.lite

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.kuro.lite.core.designsystem.theme.KuroTheme
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.core.telemetry.TelemetryAggregator
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.domain.RitualSlots
import com.kuro.lite.feature.ritual.ui.RitualPreScanScreen
import java.time.LocalDate
import java.util.Locale

class RitualPreScanActivity : ComponentActivity() {
    private val hasCameraPermission = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission.value = granted
        if (!granted) {
            Toast.makeText(this, "Нужен доступ к камере для сканирования штрихкода", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val slot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
            ?.takeIf { it == RitualSlots.SLOT_MORNING || it == RitualSlots.SLOT_EVENING }
            ?: RitualSlots.SLOT_MORNING

        val store = (application as KuroLiteApplication).container.toothbrushAlarmStore
        val requirements = store.requiredBarcodesForSlot(slot)
        if (requirements.isEmpty()) {
            Toast.makeText(this, "Сначала привяжи штрихкод пасты", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val startedAtMs = System.currentTimeMillis()
        val plannedHour = if (slot == RitualSlots.SLOT_MORNING) store.morningHour else store.eveningHour
        val plannedMinute = if (slot == RitualSlots.SLOT_MORNING) store.morningMinute else store.eveningMinute
        val plannedTime = String.format(Locale.US, "%02d:%02d", plannedHour, plannedMinute)
        KuroTelemetry.logEvent(
            this,
            "ritual_started",
            mapOf("slot" to slot, "mode" to "pre_scan", "plannedTime" to plannedTime),
            source = "ritual"
        )

        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasCameraPermission.value = granted
        if (!granted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            val permissionGranted by hasCameraPermission
            KuroTheme {
                RitualPreScanScreen(
                    slot = slot,
                    requirements = requirements,
                    permissionGranted = permissionGranted,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onCompleted = {
                        val today = LocalDate.now().toString()
                        store.markCompletedForDate(slot, today)
                        RitualReminderReceiver.cancelNotification(this@RitualPreScanActivity, slot)
                        ToothbrushAlarmScheduler.rescheduleAll(this@RitualPreScanActivity)
                        val completedAtMs = System.currentTimeMillis()
                        val durationSec = ((completedAtMs - startedAtMs) / 1000L).coerceAtLeast(0L)
                        val hashes = requirements.joinToString(",") { TelemetryAggregator.hashShort(it.value) }
                        KuroTelemetry.logEvent(
                            this@RitualPreScanActivity,
                            "ritual_precompleted",
                            mapOf(
                                "slot" to slot,
                                "date" to today,
                                "scanCount" to requirements.size,
                                "startedAt" to startedAtMs,
                                "completedAt" to completedAtMs,
                                "durationSec" to durationSec,
                                "plannedTime" to plannedTime,
                                "barcodeHashes" to hashes
                            ),
                            source = "ritual"
                        )
                        val hour = if (slot == RitualSlots.SLOT_MORNING) store.morningHour else store.eveningHour
                        val minute = if (slot == RitualSlots.SLOT_MORNING) store.morningMinute else store.eveningMinute
                        val timeStr = String.format(Locale.US, "%02d:%02d", hour, minute)
                        val prefix = if (slot == RitualSlots.SLOT_MORNING) "Утро" else "Вечер"
                        Toast.makeText(
                            this@RitualPreScanActivity,
                            "$prefix выполнено — в $timeStr сегодня не зазвонит",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    },
                    onCancel = { finish() }
                )
            }
        }
    }
}
