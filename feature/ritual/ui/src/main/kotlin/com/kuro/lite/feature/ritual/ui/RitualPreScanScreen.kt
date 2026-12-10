package com.kuro.lite.feature.ritual.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.component.BarcodeViewfinderOverlay
import com.kuro.lite.core.designsystem.component.KuroAtmosphereScaffold
import com.kuro.lite.core.designsystem.component.KuroButtonStyle
import com.kuro.lite.core.designsystem.component.KuroFloatingEmbersCanvas
import com.kuro.lite.core.designsystem.component.KuroTactileButton
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTypography
import com.kuro.lite.feature.ritual.domain.BarcodeRequirement
import com.kuro.lite.feature.ritual.domain.RitualSlots

@Composable
fun RitualPreScanScreen(
    slot: String,
    requirements: List<BarcodeRequirement>,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onCompleted: () -> Unit,
    onCancel: () -> Unit
) {
    val isMorning = slot == RitualSlots.SLOT_MORNING
    val accent = if (isMorning) KuroColors.GoldMist else KuroColors.VermilionGlow
    var torchEnabled by remember { mutableStateOf(false) }
    var scannedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var scanNotice by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    KuroAtmosphereScaffold(accentColor = accent) {
        KuroFloatingEmbersCanvas(
            accentColor = accent,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isMorning) "Ранний ритуал · Утро" else "Ранний ритуал · Вечер",
                    style = KuroTypography.EditorialDisplay.copy(
                        fontSize = 24.sp,
                        lineHeight = 30.sp
                    )
                )
                Text(
                    text = "Отсканируй заранее — сегодняшний будильник не зазвонит.",
                    fontSize = 13.sp,
                    color = KuroColors.Ash
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                requirements.forEach { req ->
                    val done = req.id in scannedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xC80B0B10))
                            .border(
                                1.dp,
                                (if (done) KuroColors.Jade else accent).copy(alpha = 0.45f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (done) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = KuroColors.Jade,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(accent, CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "${req.label} · ${req.masked}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (done) KuroColors.Jade else KuroColors.Washi
                        )
                    }
                }
            }

            AnimatedVisibility(visible = scanNotice != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KuroColors.AmberContainer,
                    border = BorderStroke(1.dp, KuroColors.Amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = scanNotice.orEmpty(),
                        color = KuroColors.Amber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(KuroColors.InkSurface),
                contentAlignment = Alignment.Center
            ) {
                if (permissionGranted) {
                    BarcodeScannerPreview(
                        modifier = Modifier.fillMaxSize(),
                        torchEnabled = torchEnabled,
                        onBarcodeDetected = { rawCode ->
                            if (finished) return@BarcodeScannerPreview
                            val code = rawCode.trim()
                            if (code.isEmpty()) return@BarcodeScannerPreview

                            val matched = requirements.firstOrNull { it.value == code }
                            mainHandler.post {
                                if (finished) return@post
                                when {
                                    matched == null -> {
                                        scanNotice = "Не тот штрихкод — нужен ${requirements.firstOrNull { it.id !in scannedIds }?.label ?: "ритуал"}"
                                    }
                                    matched.id in scannedIds -> {
                                        scanNotice = "${matched.label} уже отсканирован"
                                    }
                                    else -> {
                                        val next = scannedIds + matched.id
                                        scannedIds = next
                                        scanNotice = null
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (requirements.all { it.id in next }) {
                                            finished = true
                                            onCompleted()
                                        }
                                    }
                                }
                            }
                        }
                    )
                    BarcodeViewfinderOverlay(
                        modifier = Modifier.fillMaxSize(),
                        accentColor = accent
                    )
                } else {
                    KuroTactileButton(
                        text = "Разрешить камеру",
                        style = KuroButtonStyle.Primary,
                        onClick = onRequestPermission
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                KuroTactileButton(
                    text = if (torchEnabled) "Выключить" else "Фонарик",
                    icon = if (torchEnabled) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn,
                    style = if (torchEnabled) KuroButtonStyle.Amber else KuroButtonStyle.Obsidian,
                    onClick = { torchEnabled = !torchEnabled },
                    modifier = Modifier.weight(1f)
                )

                KuroTactileButton(
                    text = "Отмена",
                    style = KuroButtonStyle.Obsidian,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
