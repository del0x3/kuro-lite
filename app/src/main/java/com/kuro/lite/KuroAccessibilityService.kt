package com.kuro.lite

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.guard.data.AccessibilityTreeExtractor
import com.kuro.lite.feature.guard.data.GuardRuntimeState
import com.kuro.lite.feature.guard.domain.AccessDecision
import com.kuro.lite.feature.guard.domain.AccessPolicy
import com.kuro.lite.feature.guard.domain.AccessTarget
import com.kuro.lite.feature.guard.domain.AccessTargetFacts
import com.kuro.lite.feature.guard.domain.AccessTargetResolver
import com.kuro.lite.feature.guard.domain.DenyReason
import com.kuro.lite.feature.guard.domain.TelegramSurface
import com.kuro.lite.feature.guard.domain.TelegramUiClassifier
import com.kuro.lite.feature.network.data.KuroNetworkController
import com.kuro.lite.feature.night.data.KuroNightController
import com.kuro.lite.feature.ritual.data.RitualAlarmRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class KuroAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var targetResolver: AccessTargetResolver
    private val telegramClassifier = TelegramUiClassifier()
    private var lastBlockedTarget: String? = null
    private var lastBlockedAt = 0L
    private var lastAlarmBringToFrontAt = 0L
    @Volatile private var pendingAfterUnlock = false
    private var screenReceiverRegistered = false
    private var packageReceiverRegistered = false
    private var contextReceiverRegistered = false
    private var heartbeatJob: Job? = null
    private var currentIncludeContent: Boolean? = null
    private var lastSettingsProbeCategory: String? = null
    private var lastSettingsProbeAt = 0L

    private val contextReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
            val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED ->
                    KuroTelemetry.logEvent(context, "charging_start", mapOf("batteryPct" to pct), source = "l1")
                Intent.ACTION_POWER_DISCONNECTED ->
                    KuroTelemetry.logEvent(context, "charging_stop", mapOf("batteryPct" to pct), source = "l1")
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val state = intent.getBooleanExtra("state", false)
                    KuroTelemetry.logEvent(context, "airplane_mode", mapOf("airplane" to if (state) "1" else "0"), source = "l1")
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    KuroTelemetry.logEvent(
                        context,
                        "power_save_changed",
                        mapOf("powerSave" to (pm?.isPowerSaveMode == true).toString(), "batteryPct" to pct),
                        source = "l1"
                    )
                }
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            val eventType = when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED -> if (replacing) "package_updated" else "package_installed"
                Intent.ACTION_PACKAGE_REMOVED -> if (replacing) null else "package_removed"
                else -> null
            } ?: return
            KuroTelemetry.logEvent(context, eventType, mapOf("pkg" to pkg, "replacing" to replacing))
            if (eventType == "package_removed" && (pkg == context.packageName || pkg == "com.kuro.launcher")) {
                KuroTelemetry.logEvent(context, "uninstall_attempt", mapOf("pkg" to pkg), source = "l1")
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> KuroTelemetry.recordScreenEvent(context, "screen_on")
                Intent.ACTION_USER_PRESENT -> {
                    pendingAfterUnlock = true
                    KuroTelemetry.recordScreenEvent(context, "user_present")
                }
                Intent.ACTION_SCREEN_OFF -> {
                    pendingAfterUnlock = false
                    KuroTelemetry.recordScreenEvent(context, "screen_off")
                }
            }
        }
    }

    override fun onServiceConnected() {
        targetResolver = AccessTargetResolver(
            ownServiceLabel = applicationInfo.loadLabel(packageManager).toString(),
            ownServiceDescription = getString(R.string.kuro_accessibility_service_description)
        )
        updateEventSubscription(includeSettingsContent = false)
        GuardRuntimeState.setAccessibilityRunning(true)
        if (!screenReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            screenReceiverRegistered = true
        }
        if (!packageReceiverRegistered) {
            val pkgFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(this, packageReceiver, pkgFilter, ContextCompat.RECEIVER_EXPORTED)
            packageReceiverRegistered = true
        }
        if (!contextReceiverRegistered) {
            val ctxFilter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            ContextCompat.registerReceiver(this, contextReceiver, ctxFilter, ContextCompat.RECEIVER_EXPORTED)
            contextReceiverRegistered = true
        }
        KuroNetworkController.start(this)
        KuroTelemetry.logEvent(this, "accessibility_connected")
        KuroTelemetry.recordCollectorState(this, "l1", true, "connected")
        KuroTelemetry.runFullHealthSnapshot(this)
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                KuroTelemetry.recordCollectorHeartbeat(this@KuroAccessibilityService, "l1")
                delay(60_000L)
            }
        }
    }

    override fun onDestroy() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        GuardRuntimeState.setAccessibilityRunning(false)
        KuroNetworkController.stop(this)
        KuroTelemetry.flushActiveSession(this)
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            screenReceiverRegistered = false
        }
        if (packageReceiverRegistered) {
            try {
                unregisterReceiver(packageReceiver)
            } catch (_: Exception) {
            }
            packageReceiverRegistered = false
        }
        if (contextReceiverRegistered) {
            try {
                unregisterReceiver(contextReceiver)
            } catch (_: Exception) {
            }
            contextReceiverRegistered = false
        }
        KuroTelemetry.logEvent(this, "accessibility_disconnected")
        KuroTelemetry.recordCollectorState(this, "l1", false, "destroy")
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                KuroTelemetry.recordInteraction(KuroTelemetry.INTERACTION_CLICK)
                return
            }
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                KuroTelemetry.recordInteraction(KuroTelemetry.INTERACTION_LONG_CLICK)
                return
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                KuroTelemetry.recordInteraction(KuroTelemetry.INTERACTION_SCROLL)
                return
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                KuroTelemetry.recordInteraction(KuroTelemetry.INTERACTION_TEXT_EDIT)
                return
            }
        }

        KuroTelemetry.captureScreenTimeAndSummaryIfDue(this)
        KuroTelemetry.checkSystemIntegrityIfDue(
            context = this,
            authorizedDnsFallbackProvider = { KuroNetworkController.isAuthorizedFallbackActive(this) }
        )
        KuroNightController.auditNightComplianceIfDue(this)
        val eventPackageName = event.packageName?.toString()
        if (RitualAlarmRuntimeState.isRinging.value) {
            val activePkg = rootInActiveWindow?.packageName?.toString()
            if (
                activePkg == packageName ||
                isImePackage(eventPackageName) ||
                isImePackage(activePkg) ||
                eventPackageName in AccessTargetResolver.PERMISSION_CONTROLLER_PACKAGES ||
                activePkg in AccessTargetResolver.PERMISSION_CONTROLLER_PACKAGES
            ) {
                return
            }
            val fgPkg = activePkg ?: eventPackageName
            val now = System.currentTimeMillis()
            if (fgPkg != null && fgPkg != packageName && now - lastAlarmBringToFrontAt >= ALARM_BRING_TO_FRONT_THROTTLE_MS) {
                lastAlarmBringToFrontAt = now
                val alarmIntent = Intent(this, ToothbrushAlarmActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                try {
                    startActivity(alarmIntent)
                } catch (_: Exception) {
                }
            }
            return
        }

        val needsRoot = eventPackageName == null ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            isMonitoredPackage(eventPackageName)
        val activeRoot = if (needsRoot) rootInActiveWindow else null

        val activePackageName = activeRoot?.packageName?.toString()
        val packageName =
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                eventPackageName ?: activePackageName
            } else {
                activePackageName ?: eventPackageName
            }

        val isSettingsOrInstallerOrTelegram = isMonitoredPackage(packageName)

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            updateEventSubscription(includeSettingsContent = isSettingsOrInstallerOrTelegram)
        }

        if (!isRelevantEvent(event.eventType, packageName)) return

        val settingsFacts = activeRoot?.takeIf {
            packageName == AccessTargetResolver.ANDROID_SETTINGS_PACKAGE ||
                packageName in AccessTargetResolver.PACKAGE_INSTALLER_PACKAGES ||
                packageName in AccessTargetResolver.PERMISSION_CONTROLLER_PACKAGES
        }?.let(AccessibilityTreeExtractor::collectSettingsFacts)

        val resolvedClass = event.className?.toString() ?: activeRoot?.className?.toString()
        if (packageName == AccessTargetResolver.ANDROID_SETTINGS_PACKAGE) {
            logSettingsProbeIfDue(resolvedClass, settingsFacts?.first.orEmpty().toList())
        }

        val target = if (packageName == TelegramUiClassifier.PACKAGE && activeRoot?.packageName?.toString() == packageName) {
            AccessTarget.Telegram(telegramClassifier.classify(AccessibilityTreeExtractor.collectTelegramFacts(activeRoot)))
        } else {
            targetResolver.resolve(
                AccessTargetFacts(
                    packageName = packageName,
                    className = resolvedClass,
                    visibleTexts = settingsFacts?.first.orEmpty(),
                    settingsViewIds = settingsFacts?.second.orEmpty()
                )
            )
        } ?: return

        val container = (application as KuroLiteApplication).container
        val emergencyActive = container.emergencyStore.isActive()
        val decision = AccessPolicy.evaluate(
            target = target,
            allowedApps = container.allowedAppsStore.getAllowedPackages(),
            emergencyActive = emergencyActive
        )

        if (decision is AccessDecision.Deny) {
            val afterUnlock = pendingAfterUnlock
            if (afterUnlock && !isTelemetryIgnoredPackage(packageName)) {
                pendingAfterUnlock = false
            }
            enforceDeny(target, decision.reason, afterUnlock)
            return
        }

        if (!packageName.isNullOrBlank() && !isImePackage(packageName)) {
            if (packageName in LAUNCHER_OR_SHELL_PACKAGES) {
                KuroTelemetry.endActiveSession(this, packageName)
            } else if (packageName != this.packageName) {
                val afterUnlock = pendingAfterUnlock
                if (afterUnlock) {
                    pendingAfterUnlock = false
                }
                KuroTelemetry.recordForegroundTransition(this, packageName, emergencyActive, justUnlocked = afterUnlock)
            }
        }
    }

    override fun onInterrupt() {}

    private fun isTelemetryIgnoredPackage(pkg: String?): Boolean =
        pkg == null || pkg == this.packageName || pkg in LAUNCHER_OR_SHELL_PACKAGES || isImePackage(pkg)

    private fun isImePackage(pkg: String?): Boolean =
        pkg != null && (
            pkg.contains("inputmethod", ignoreCase = true) ||
                pkg.contains("honeyboard", ignoreCase = true) ||
                pkg.contains("keyboard", ignoreCase = true) ||
                pkg.contains("gboard", ignoreCase = true)
            )

    private fun enforceDeny(target: AccessTarget, reason: DenyReason, afterUnlock: Boolean) {
        val targetLabel = when (target) {
            is AccessTarget.App -> target.packageName
            is AccessTarget.Telegram -> "telegram_${target.surface.name.lowercase()}"
            AccessTarget.AccessibilityServicesScreen -> "accessibility_services"
            AccessTarget.KuroAccessibilityScreen -> "kuro_accessibility_screen"
            AccessTarget.AppManagementScreen -> "app_management_screen"
            AccessTarget.KuroRemovalScreen -> "kuro_removal_screen"
        }

        val now = System.currentTimeMillis()
        val shouldNotify = targetLabel != lastBlockedTarget || now - lastBlockedAt >= BLOCKED_DEDUP_MS
        if (shouldNotify) {
            lastBlockedTarget = targetLabel
            lastBlockedAt = now
            KuroTelemetry.recordBlockedAttempt(this, targetLabel, reason.name, afterUnlock)
        }

        if (reason == DenyReason.TELEGRAM_CHANNEL_RESTRICTED && target is AccessTarget.Telegram) {
            if (shouldNotify) {
                Toast.makeText(this, "KURO Lite: каналы и паблики Telegram заблокированы", Toast.LENGTH_SHORT).show()
            }
            if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                serviceScope.launch {
                    delay(TELEGRAM_BACK_SETTLE_MS)
                    rootInActiveWindow?.takeIf { it.packageName?.toString() == TelegramUiClassifier.PACKAGE }?.let { root ->
                        val surface = telegramClassifier.classify(AccessibilityTreeExtractor.collectTelegramFacts(root))
                        if (surface in setOf(TelegramSurface.DISCOVERY, TelegramSurface.BROADCAST, TelegramSurface.WEBVIEW)) {
                            performGlobalAction(GLOBAL_ACTION_HOME)
                        }
                    }
                }
                return
            }
        }

        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun isMonitoredPackage(packageName: String?): Boolean =
        packageName == AccessTargetResolver.ANDROID_SETTINGS_PACKAGE ||
            packageName == TelegramUiClassifier.PACKAGE ||
            packageName in AccessTargetResolver.PACKAGE_INSTALLER_PACKAGES ||
            packageName in AccessTargetResolver.PERMISSION_CONTROLLER_PACKAGES

    private fun updateEventSubscription(includeSettingsContent: Boolean) {
        if (currentIncludeContent == includeSettingsContent) return
        currentIncludeContent = includeSettingsContent
        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            eventTypes =
                BASE_EVENT_TYPES or
                    if (includeSettingsContent) {
                        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                    } else {
                        0
                    }
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.DEFAULT
            notificationTimeout = 80L
        }
    }

    private fun logSettingsProbeIfDue(className: String?, visibleTexts: List<String>) {
        val joined = (listOfNotNull(className) + visibleTexts.take(12)).joinToString(" ").lowercase()
        val category = when {
            "accessibility" in joined || "спец" in joined -> "accessibility"
            "admin" in joined || "администратор" in joined -> "device_admin"
            "datetime" in joined || "date" in joined || "дата" in joined -> "date_time"
            "privatedns" in joined || "dns" in joined -> "dns_network"
            "development" in joined || "usb" in joined || "отладк" in joined -> "developer_options"
            "battery" in joined || "батар" in joined -> "battery"
            "application" in joined || "installedapp" in joined || "приложен" in joined -> "app_info"
            else -> "other"
        }
        val now = System.currentTimeMillis()
        if (category == lastSettingsProbeCategory && now - lastSettingsProbeAt < 10_000L) return
        lastSettingsProbeCategory = category
        lastSettingsProbeAt = now
        val header = visibleTexts.firstOrNull { it.isNotBlank() }?.take(64) ?: ""
        KuroTelemetry.logEvent(
            this,
            "settings_probe",
            mapOf("category" to category, "cls" to (className ?: "").take(80), "header" to header),
            source = "l1"
        )
    }

    private fun isRelevantEvent(eventType: Int, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val monitored = isMonitoredPackage(packageName)
        return when (eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> true
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> monitored
            else -> false
        }
    }

    companion object {
        private const val BLOCKED_DEDUP_MS = 1_000L
        private const val ALARM_BRING_TO_FRONT_THROTTLE_MS = 700L
        private const val TELEGRAM_BACK_SETTLE_MS = 250L
        private val LAUNCHER_OR_SHELL_PACKAGES = setOf(
            "com.kuro.launcher",
            "com.sec.android.app.launcher",
            "com.android.systemui"
        )
        private const val BASE_EVENT_TYPES =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
    }
}
