package com.kuro.lite.feature.ritual.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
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

@Composable
fun BarcodeEnrollScreen(
    isShampoo: Boolean,
    permissionGranted: Boolean,
    pasteBarcode: String?,
    shampooBarcode: String?,
    onRequestPermission: () -> Unit,
    onEnrolled: (code: String) -> Unit,
    onCancel: () -> Unit
) {
    var torchEnabled by remember { mutableStateOf(false) }
    var duplicateWarning by remember { mutableStateOf<String?>(null) }
    var enrolled by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    KuroAtmosphereScaffold(accentColor = KuroColors.Vermilion) {
        KuroFloatingEmbersCanvas(
            accentColor = if (isShampoo) KuroColors.GoldMist else KuroColors.VermilionGlow,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isShampoo) "Шампунь / гель" else "Зубная паста",
                    style = KuroTypography.EditorialDisplay.copy(
                        fontSize = 24.sp,
                        lineHeight = 30.sp
                    )
                )
                Text(
                    text = if (isShampoo) {
                        "Наведи камеру на штрихкод бутылки в душе."
                    } else {
                        "Наведи камеру на штрихкод тюбика пасты."
                    },
                    fontSize = 13.sp,
                    color = KuroColors.Ash
                )
            }

            AnimatedVisibility(visible = duplicateWarning != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KuroColors.AmberContainer,
                    border = BorderStroke(1.dp, KuroColors.Amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = duplicateWarning.orEmpty(),
                        color = KuroColors.Amber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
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
                            if (enrolled) return@BarcodeScannerPreview
                            val code = rawCode.trim()
                            if (code.isEmpty()) return@BarcodeScannerPreview

                            if (isShampoo && code == pasteBarcode) {
                                mainHandler.post {
                                    duplicateWarning = "Это штрихкод пасты — отсканируй другой (шампунь или гель)"
                                }
                                return@BarcodeScannerPreview
                            }
                            if (!isShampoo && shampooBarcode != null && code == shampooBarcode) {
                                mainHandler.post {
                                    duplicateWarning = "Этот штрихкод уже привязан к шампуню — нужен тюбик пасты"
                                }
                                return@BarcodeScannerPreview
                            }

                            enrolled = true
                            mainHandler.post {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onEnrolled(code)
                            }
                        }
                    )
                    BarcodeViewfinderOverlay(
                        modifier = Modifier.fillMaxSize(),
                        accentColor = KuroColors.Vermilion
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
