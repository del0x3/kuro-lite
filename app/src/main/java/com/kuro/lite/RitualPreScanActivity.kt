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
                        KuroTelemetry.logEvent(
                            this@RitualPreScanActivity,
                            "ritual_precompleted",
                            mapOf("slot" to slot, "date" to today, "scanCount" to requirements.size)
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
