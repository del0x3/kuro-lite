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
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.domain.RitualSlots
import com.kuro.lite.feature.ritual.ui.BarcodeEnrollScreen

class BarcodeEnrollActivity : ComponentActivity() {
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

        val explicitTarget = intent.getStringExtra(EXTRA_TARGET)
        val legacySlot = intent.getStringExtra(ToothbrushAlarmScheduler.EXTRA_SLOT)
        val target = explicitTarget ?: if (legacySlot == RitualSlots.SLOT_MORNING) {
            RitualSlots.TARGET_SHAMPOO
        } else {
            RitualSlots.TARGET_PASTE
        }
        val isShampoo = target == RitualSlots.TARGET_SHAMPOO

        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasCameraPermission.value = granted
        if (!granted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        val store = (application as KuroLiteApplication).container.toothbrushAlarmStore

        setContent {
            val permissionGranted by hasCameraPermission
            KuroTheme {
                BarcodeEnrollScreen(
                    isShampoo = isShampoo,
                    permissionGranted = permissionGranted,
                    pasteBarcode = store.pasteBarcode,
                    shampooBarcode = store.shampooBarcode,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onEnrolled = { code ->
                        if (isShampoo) {
                            store.shampooBarcode = code
                        } else {
                            store.pasteBarcode = code
                        }
                        ToothbrushAlarmScheduler.rescheduleAll(this@BarcodeEnrollActivity)
                        val toastText = if (isShampoo) {
                            "Штрихкод шампуня сохранён! Утром активен 2× скан"
                        } else {
                            "Штрихкод пасты сохранён!"
                        }
                        Toast.makeText(this@BarcodeEnrollActivity, toastText, Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onCancel = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_TARGET = "barcode_target"
    }
}
