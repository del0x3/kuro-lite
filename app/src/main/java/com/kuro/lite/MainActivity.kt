package com.kuro.lite

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kuro.lite.core.designsystem.component.KuroFloatingEmbersCanvas
import com.kuro.lite.core.designsystem.component.KuroHankoSeal
import com.kuro.lite.core.designsystem.theme.KuroArtwork
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTheme
import com.kuro.lite.core.designsystem.theme.KuroTypography
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.guard.data.GuardRuntimeState
import com.kuro.lite.feature.guard.ui.EmergencyActiveBanner
import com.kuro.lite.feature.guard.ui.EmergencyModeDialog
import com.kuro.lite.feature.guard.ui.GuardSetupControls
import com.kuro.lite.feature.ritual.data.RitualAlarmRuntimeState
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmScheduler
import com.kuro.lite.feature.ritual.domain.RitualScheduleCalculator
import com.kuro.lite.feature.ritual.domain.RitualSlots
import com.kuro.lite.feature.ritual.ui.RitualCard
import com.kuro.lite.feature.ritual.ui.RitualKey
import kotlinx.coroutines.delay
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (RitualAlarmRuntimeState.isRinging.value) {
            startActivity(Intent(this, ToothbrushAlarmActivity::class.java))
            finish()
            return
        }
        val container = (application as KuroLiteApplication).container

        setContent {
            KuroTheme {
                MainScreen(container)
            }
        }
    }
}

@Composable
fun MainScreen(container: KuroAppContainer) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val dpm = remember { context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    val adminComponent = remember { KuroDeviceAdminReceiver.getComponentName(context) }

    val alarmStore = container.toothbrushAlarmStore
    val emergencyStore = container.emergencyStore
    val cooldownStore = container.removalCooldownStore

    var isAdminActive by remember { mutableStateOf(dpm.isAdminActive(adminComponent)) }
    var removalRemainingMs by remember { mutableStateOf(cooldownStore.statusRemainingMs()) }
    var emergencyRemainingMs by remember { mutableLongStateOf(emergencyStore.remainingMs()) }
    var pasteBarcodeMasked by remember { mutableStateOf(alarmStore.maskedPasteBarcode()) }
    var shampooBarcodeMasked by remember { mutableStateOf(alarmStore.maskedShampooBarcode()) }
    val isRunning by GuardRuntimeState.isAccessibilityRunning.collectAsState()
    val isRinging by RitualAlarmRuntimeState.isRinging.collectAsState()

    var morningHour by remember { mutableIntStateOf(alarmStore.morningHour) }
    var morningMinute by remember { mutableIntStateOf(alarmStore.morningMinute) }
    var eveningHour by remember { mutableIntStateOf(alarmStore.eveningHour) }
    var eveningMinute by remember { mutableIntStateOf(alarmStore.eveningMinute) }
    var morningCompletedDate by remember { mutableStateOf(alarmStore.morningCompletedDate) }
    var eveningCompletedDate by remember { mutableStateOf(alarmStore.eveningCompletedDate) }

    var secretTapCount by remember { mutableIntStateOf(0) }
    var lastTapAtMs by remember { mutableLongStateOf(0L) }
    var showEmergencyDialog by remember { mutableStateOf(false) }

    fun registerSecretTap() {
        val now = System.currentTimeMillis()
        val next = if (now - lastTapAtMs > 3_000L) 1 else secretTapCount + 1
        lastTapAtMs = now
        if (next >= 12) {
            secretTapCount = 0
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            showEmergencyDialog = true
        } else {
            secretTapCount = next
            if (next >= 7) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    LaunchedEffect(isRinging) {
        if (isRinging) {
            context.startActivity(Intent(context, ToothbrushAlarmActivity::class.java))
        }
    }

    LaunchedEffect(emergencyRemainingMs) {
        while (emergencyRemainingMs > 0L) {
            delay(1_000L)
            emergencyRemainingMs = emergencyStore.remainingMs()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAdminActive = dpm.isAdminActive(adminComponent)
                removalRemainingMs = cooldownStore.statusRemainingMs()
                emergencyRemainingMs = emergencyStore.remainingMs()
                pasteBarcodeMasked = alarmStore.maskedPasteBarcode()
                shampooBarcodeMasked = alarmStore.maskedShampooBarcode()
                morningCompletedDate = alarmStore.morningCompletedDate
                eveningCompletedDate = alarmStore.eveningCompletedDate
                KuroTelemetry.captureScreenTimeAndSummaryIfDue(context, force = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isArmed = isRunning && isAdminActive
    val removalStatusText = removalRemainingMs?.let { rem ->
        if (rem == 0L) {
            "Окно снятия открыто"
        } else {
            "Снятие защиты: осталось ${cooldownStore.formatRemaining(rem)}"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KuroColors.Obsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            HeroBanner(
                isArmed = isArmed,
                remainingTapsHint = if (secretTapCount in 7..11) 12 - secretTapCount else null,
                onSecretTap = ::registerSecretTap
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnimatedVisibility(visible = emergencyRemainingMs > 0L) {
                    EmergencyActiveBanner(
                        countdown = emergencyStore.formatCountdown(emergencyRemainingMs),
                        onStopEarly = {
                            emergencyStore.clear()
                            emergencyRemainingMs = 0L
                            KuroTelemetry.logEvent(context, "emergency_stopped_early")
                        }
                    )
                }

                GuardSetupControls(
                    isAccessibilityRunning = isRunning,
                    isAdminActive = isAdminActive,
                    removalStatusText = removalStatusText,
                    onEnableAccessibility = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    },
                    onEnableAdmin = {
                        context.startActivity(
                            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                                putExtra(
                                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                    "Активация администратора устройства предотвращает удаление KURO."
                                )
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }
                )

                val todayDate = LocalDate.now().toString()
                val nowMs = System.currentTimeMillis()
                val morningDoneToday = morningCompletedDate == todayDate
                val canPreScanMorning = pasteBarcodeMasked != null &&
                    RitualScheduleCalculator.canPreCompleteSlot(
                        morningHour,
                        morningMinute,
                        nowMs,
                        morningCompletedDate
                    )
                val eveningDoneToday = eveningCompletedDate == todayDate
                val canPreScanEvening = pasteBarcodeMasked != null &&
                    RitualScheduleCalculator.canPreCompleteSlot(
                        eveningHour,
                        eveningMinute,
                        nowMs,
                        eveningCompletedDate
                    )

                RitualCard(
                    artResId = KuroArtwork.morning,
                    icon = Icons.Rounded.WbTwilight,
                    accentColor = KuroColors.GoldMist,
                    title = "Утро",
                    hour = morningHour,
                    minute = morningMinute,
                    controlsEnabled = !isRinging,
                    statusLabel = if (morningDoneToday) "Выполнено · не зазвонит сегодня" else null,
                    preScanAction = if (canPreScanMorning) {
                        {
                            context.startActivity(
                                Intent(context, RitualPreScanActivity::class.java).apply {
                                    putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, RitualSlots.SLOT_MORNING)
                                }
                            )
                        }
                    } else {
                        null
                    },
                    onTimeClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        TimePickerDialog(
                            context,
                            { _, h, m ->
                                morningHour = h
                                morningMinute = m
                                alarmStore.morningHour = h
                                alarmStore.morningMinute = m
                                ToothbrushAlarmScheduler.rescheduleAll(context)
                            },
                            morningHour,
                            morningMinute,
                            true
                        ).show()
                    },
                    keys = listOf(
                        RitualKey(
                            label = if (pasteBarcodeMasked != null) "Паста · $pasteBarcodeMasked" else "Паста · привязать",
                            isReady = pasteBarcodeMasked != null,
                            onClick = {
                                context.startActivity(
                                    Intent(context, BarcodeEnrollActivity::class.java).apply {
                                        putExtra(BarcodeEnrollActivity.EXTRA_TARGET, RitualSlots.TARGET_PASTE)
                                    }
                                )
                            }
                        ),
                        RitualKey(
                            label = if (shampooBarcodeMasked != null) "Шампунь · $shampooBarcodeMasked" else "Шампунь · привязать",
                            isReady = shampooBarcodeMasked != null,
                            onClick = {
                                context.startActivity(
                                    Intent(context, BarcodeEnrollActivity::class.java).apply {
                                        putExtra(BarcodeEnrollActivity.EXTRA_TARGET, RitualSlots.TARGET_SHAMPOO)
                                    }
                                )
                            }
                        )
                    )
                )

                RitualCard(
                    artResId = KuroArtwork.evening,
                    icon = Icons.Rounded.NightsStay,
                    accentColor = KuroColors.VermilionGlow,
                    title = "Вечер",
                    hour = eveningHour,
                    minute = eveningMinute,
                    controlsEnabled = !isRinging,
                    statusLabel = if (eveningDoneToday) "Выполнено · не зазвонит сегодня" else null,
                    preScanAction = if (canPreScanEvening) {
                        {
                            context.startActivity(
                                Intent(context, RitualPreScanActivity::class.java).apply {
                                    putExtra(ToothbrushAlarmScheduler.EXTRA_SLOT, RitualSlots.SLOT_EVENING)
                                }
                            )
                        }
                    } else {
                        null
                    },
                    onTimeClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        TimePickerDialog(
                            context,
                            { _, h, m ->
                                eveningHour = h
                                eveningMinute = m
                                alarmStore.eveningHour = h
                                alarmStore.eveningMinute = m
                                ToothbrushAlarmScheduler.rescheduleAll(context)
                            },
                            eveningHour,
                            eveningMinute,
                            true
                        ).show()
                    },
                    keys = listOf(
                        RitualKey(
                            label = if (pasteBarcodeMasked != null) "Паста · $pasteBarcodeMasked" else "Паста · привязать",
                            isReady = pasteBarcodeMasked != null,
                            onClick = {
                                context.startActivity(
                                    Intent(context, BarcodeEnrollActivity::class.java).apply {
                                        putExtra(BarcodeEnrollActivity.EXTRA_TARGET, RitualSlots.TARGET_PASTE)
                                    }
                                )
                            }
                        )
                    )
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            ToothbrushAlarmScheduler.scheduleTestAlarm(context, 5)
                            Toast.makeText(context, "Будильник через 5 секунд", Toast.LENGTH_SHORT).show()
                        },
                        enabled = !isRinging
                    ) {
                        Text(
                            text = "Проверить будильник",
                            fontSize = 13.sp,
                            color = KuroColors.Mist
                        )
                    }
                }
            }
        }

        if (showEmergencyDialog) {
            EmergencyModeDialog(
                onDismiss = { showEmergencyDialog = false },
                onActivated = {
                    emergencyStore.activate()
                    emergencyRemainingMs = emergencyStore.remainingMs()
                    showEmergencyDialog = false
                    KuroTelemetry.logEvent(context, "emergency_activated")
                }
            )
        }
    }
}

@Composable
private fun HeroBanner(
    isArmed: Boolean,
    remainingTapsHint: Int?,
    onSecretTap: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
    ) {
        Image(
            painter = painterResource(id = KuroArtwork.hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        KuroFloatingEmbersCanvas(
            accentColor = if (isArmed) KuroColors.GoldMist else KuroColors.VermilionGlow,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x4D0A0A0D),
                        0.55f to Color(0x520A0A0D),
                        0.88f to Color(0xDE0A0A0D),
                        1.0f to KuroColors.Obsidian
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onSecretTap
                    )
                    .padding(end = 24.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "KURO",
                        style = KuroTypography.EditorialDisplay.copy(
                            fontSize = 28.sp,
                            letterSpacing = 7.sp
                        )
                    )
                    if (remainingTapsHint != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Ещё $remainingTapsHint",
                            fontSize = 11.sp,
                            color = KuroColors.Mist
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSecretTap
                )
            ) {
                KuroHankoSeal(
                    isArmed = isArmed,
                    isRinging = false,
                    modifier = Modifier.size(46.dp)
                )
            }
        }
    }
}
