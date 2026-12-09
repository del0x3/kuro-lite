package com.kuro.lite.feature.ritual.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.component.BarcodeViewfinderOverlay
import com.kuro.lite.core.designsystem.component.KuroButtonStyle
import com.kuro.lite.core.designsystem.component.KuroFloatingEmbersCanvas
import com.kuro.lite.core.designsystem.component.KuroHairlineCard
import com.kuro.lite.core.designsystem.component.KuroHankoSeal
import com.kuro.lite.core.designsystem.component.KuroTactileButton
import com.kuro.lite.core.designsystem.theme.KuroArtwork
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTypography
import com.kuro.lite.core.domain.AlarmMathChallenge
import com.kuro.lite.feature.ritual.domain.BarcodeRequirement
import com.kuro.lite.feature.ritual.domain.RitualSlots
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun AlarmRingingScreen(
    slot: String,
    requirements: List<BarcodeRequirement>,
    hasCamera: Boolean,
    isDismissed: () -> Boolean,
    onBindFirstPaste: (String) -> Unit,
    onScanEvent: (String) -> Unit = {},
    onDismiss: (method: String) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var completedIds by remember { mutableStateOf(emptySet<String>()) }
    var lastAcceptedAt by remember { mutableLongStateOf(0L) }
    var progressBanner by remember { mutableStateOf<String?>(null) }
    var wrongBarcodeText by remember { mutableStateOf<String?>(null) }

    var torchEnabled by remember { mutableStateOf(false) }
    var mathMode by remember { mutableStateOf(!hasCamera) }
    val problems = remember { AlarmMathChallenge.generate(3) }
    var problemIndex by remember { mutableIntStateOf(0) }
    var answerInput by remember { mutableStateOf("") }
    var mathError by remember { mutableStateOf(false) }

    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    var clockText by remember { mutableStateOf(LocalTime.now().format(timeFormatter)) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = LocalTime.now().format(timeFormatter)
            delay(10_000L)
        }
    }

    val slotTitle = when (slot) {
        RitualSlots.SLOT_MORNING -> "Утро"
        RitualSlots.SLOT_TEST -> "Проверка"
        else -> "Вечер"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KuroColors.ObsidianDeep)
    ) {
        Image(
            painter = painterResource(id = KuroArtwork.alarmEclipse),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        KuroFloatingEmbersCanvas(
            accentColor = KuroColors.VermilionGlow,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x55070709),
                        0.42f to Color(0xA8070709),
                        0.75f to Color(0xEE070709),
                        1.0f to KuroColors.ObsidianDeep
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KuroHankoSeal(
                isArmed = true,
                isRinging = true,
                modifier = Modifier.size(56.dp)
            )

            Text(
                text = clockText,
                style = KuroTypography.EditorialTime.copy(
                    fontSize = 50.sp,
                    color = KuroColors.Washi
                )
            )

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xCC2C1312),
                border = BorderStroke(1.dp, KuroColors.Vermilion.copy(alpha = 0.65f))
            ) {
                Text(
                    text = slotTitle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.8.sp,
                    color = KuroColors.VermilionGlow,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            AnimatedContent(
                targetState = !mathMode && hasCamera,
                label = "alarm_mode"
            ) { showScanner ->
                if (showScanner) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (requirements.size == 2) {
                            DoubleScanChecklistStrip(
                                requirements = requirements,
                                completedIds = completedIds
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(KuroColors.InkSurface)
                        ) {
                            BarcodeScannerPreview(
                                modifier = Modifier.fillMaxSize(),
                                torchEnabled = torchEnabled,
                                onBarcodeDetected = { rawCode ->
                                    if (isDismissed()) return@BarcodeScannerPreview
                                    val code = rawCode.trim()
                                    if (code.isEmpty()) return@BarcodeScannerPreview

                                    if (requirements.isEmpty()) {
                                        onBindFirstPaste(code)
                                        mainHandler.post {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDismiss("barcode_first_bind")
                                        }
                                        return@BarcodeScannerPreview
                                    }

                                    val matched = requirements.firstOrNull { it.value == code }
                                    val now = System.currentTimeMillis()
                                    if (matched != null) {
                                        if (matched.id !in completedIds) {
                                            val updated = completedIds + matched.id
                                            val nextRemaining = requirements.firstOrNull { it.id !in updated }
                                            mainHandler.post {
                                                completedIds = updated
                                                lastAcceptedAt = now
                                                wrongBarcodeText = null
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (nextRemaining == null) {
                                                    val method = if (requirements.size >= 2) "barcode_double" else "barcode_paste"
                                                    onDismiss(method)
                                                } else {
                                                    progressBanner =
                                                        "✓ ${matched.label} засчитано! Теперь отсканируй: ${nextRemaining.label} (${nextRemaining.masked})"
                                                }
                                            }
                                        } else if (now - lastAcceptedAt > 1500L) {
                                            val nextRemaining = requirements.firstOrNull { it.id !in completedIds }
                                            if (nextRemaining != null) {
                                                onScanEvent("alarm_duplicate_barcode")
                                                mainHandler.post {
                                                    wrongBarcodeText =
                                                        "${matched.label} уже отсканировано — теперь нужен ${nextRemaining.label}"
                                                }
                                            }
                                        }
                                    } else {
                                        val nextRemaining = requirements.firstOrNull { it.id !in completedIds }
                                        if (nextRemaining != null) {
                                            onScanEvent("alarm_wrong_barcode")
                                            mainHandler.post {
                                                wrongBarcodeText =
                                                    "Другой штрихкод ($code) — нужен ${nextRemaining.label}"
                                            }
                                        }
                                    }
                                }
                            )
                            BarcodeViewfinderOverlay(
                                modifier = Modifier.fillMaxSize(),
                                accentColor = KuroColors.Vermilion
                            )
                        }

                        KuroTactileButton(
                            text = if (torchEnabled) "Выключить фонарик" else "Включить фонарик",
                            icon = if (torchEnabled) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn,
                            style = if (torchEnabled) KuroButtonStyle.Amber else KuroButtonStyle.Obsidian,
                            onClick = { torchEnabled = !torchEnabled },
                            modifier = Modifier.fillMaxWidth()
                        )

                        KuroHairlineCard(
                            containerColor = KuroColors.InkGlass,
                            accentBorderColor = if (progressBanner != null) KuroColors.Jade else null
                        ) {
                            val nextPending = requirements.firstOrNull { it.id !in completedIds }
                            val defaultPrompt = when {
                                requirements.isEmpty() ->
                                    "Штрихкод ещё не задан — отсканируй пасту, чтобы привязать и выключить"
                                requirements.size == 2 && completedIds.isEmpty() ->
                                    "Шаг 1 из 2: отсканируй пасту (${requirements[0].masked}), затем шампунь (${requirements[1].masked})"
                                nextPending != null ->
                                    "Наведи камеру на штрихкод: ${nextPending.label} (${nextPending.masked})"
                                else -> "Готово!"
                            }
                            Text(
                                text = progressBanner ?: defaultPrompt,
                                fontSize = 14.sp,
                                color = if (progressBanner != null) KuroColors.Jade else KuroColors.Washi,
                                fontWeight = if (progressBanner != null) FontWeight.SemiBold else FontWeight.Normal,
                                lineHeight = 20.sp
                            )
                            AnimatedVisibility(visible = wrongBarcodeText != null) {
                                Text(
                                    text = wrongBarcodeText.orEmpty(),
                                    color = KuroColors.Amber,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }

                        KuroTactileButton(
                            text = "Я не дома / нет штрихкода",
                            style = KuroButtonStyle.Obsidian,
                            onClick = { mathMode = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    val currentProblem = problems[problemIndex]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        KuroHairlineCard(
                            containerColor = KuroColors.InkGlass,
                            accentBorderColor = KuroColors.Amber
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "АВАРИЙНЫЙ ВЫХОД",
                                    fontSize = 11.sp,
                                    letterSpacing = 1.6.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = KuroColors.Amber
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    repeat(problems.size) { index ->
                                        val dotColor = when {
                                            index < problemIndex -> KuroColors.Jade
                                            index == problemIndex -> KuroColors.Amber
                                            else -> KuroColors.HairlineTop
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(dotColor, CircleShape)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "${currentProblem.a} × ${currentProblem.b}",
                                style = KuroTypography.EditorialTime.copy(
                                    fontSize = 44.sp,
                                    color = KuroColors.Washi
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(14.dp))

                            OutlinedTextField(
                                value = answerInput,
                                onValueChange = {
                                    answerInput = it.filter(Char::isDigit)
                                    mathError = false
                                },
                                label = { Text("Ответ") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = mathError,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = KuroColors.Vermilion,
                                    unfocusedBorderColor = KuroColors.HairlineTop,
                                    focusedTextColor = KuroColors.Washi,
                                    unfocusedTextColor = KuroColors.Washi
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (mathError) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Неверно, попробуй ещё раз",
                                    color = KuroColors.VermilionGlow,
                                    fontSize = 13.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            KuroTactileButton(
                                text = "Подтвердить",
                                style = KuroButtonStyle.Primary,
                                onClick = {
                                    if (AlarmMathChallenge.isCorrect(currentProblem, answerInput)) {
                                        answerInput = ""
                                        mathError = false
                                        if (problemIndex + 1 >= problems.size) {
                                            onDismiss("math_fallback")
                                        } else {
                                            problemIndex += 1
                                        }
                                    } else {
                                        onScanEvent("alarm_math_wrong")
                                        mathError = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (hasCamera) {
                            TextButton(onClick = { mathMode = false }) {
                                Text("Вернуться к сканеру", color = KuroColors.Ash)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DoubleScanChecklistStrip(
    requirements: List<BarcodeRequirement>,
    completedIds: Set<String>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        requirements.forEachIndexed { idx, req ->
            val done = req.id in completedIds
            val tone = if (done) KuroColors.Jade else KuroColors.VermilionGlow
            val bg = if (done) KuroColors.JadeContainer.copy(alpha = 0.85f) else KuroColors.InkGlass

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                border = BorderStroke(1.dp, tone.copy(alpha = if (done) 0.7f else 0.45f)),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (done) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = KuroColors.Jade,
                            modifier = Modifier.size(15.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(KuroColors.VermilionGlow, CircleShape)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (req.id == RitualSlots.TARGET_PASTE) "Паста" else "Шампунь",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = KuroColors.Washi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (idx == 0 && requirements.size > 1) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = KuroColors.Mist,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
