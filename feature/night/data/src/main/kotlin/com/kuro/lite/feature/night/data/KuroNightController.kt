package com.kuro.lite.feature.night.data

import android.content.Context
import com.kuro.lite.core.telemetry.KuroTelemetry
import com.kuro.lite.feature.night.domain.NightConfig
import com.kuro.lite.feature.night.domain.NightSchedulePolicy
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates KURO Night activation, morning restoration, reboot reconciliation, and passive audit.
 */
object KuroNightController {
    private const val AUDIT_INTERVAL_MS = 2L * 60L * 1000L
    private const val BRIGHTNESS_ENFORCE_INTERVAL_MS = 1_500L
    private val lastAuditMs = AtomicLong(0L)
    private val lastEnforceMs = AtomicLong(0L)
    @Volatile private var cachedNightActive: Boolean? = null
    @Volatile private var lastLoggedBrightness: Int = -1
    @Volatile private var lastGrayscaleTamperLogged = false
    @Volatile private var lastExtraDimTamperLogged = false

    fun activateNight(
        context: Context,
        trigger: String = "schedule",
        config: NightConfig = NightConfig()
    ): Boolean {
        val store = KuroNightStore(context)
        val currentSnapshot = KuroNightDisplayAdapter.readSnapshot(context)
        store.saveSnapshotIfAbsent(currentSnapshot)
        val applied = KuroNightDisplayAdapter.applyNightDisplay(context, config)
        store.isNightActive = true
        cachedNightActive = true
        store.lastActivatedAtMs = System.currentTimeMillis()
        lastLoggedBrightness = -1
        lastGrayscaleTamperLogged = false
        lastExtraDimTamperLogged = false
        KuroTelemetry.logEvent(
            context,
            "night_activated",
            mapOf("trigger" to trigger, "applied" to applied)
        )
        return applied
    }

    fun restoreDay(
        context: Context,
        trigger: String = "schedule"
    ): Boolean {
        val store = KuroNightStore(context)
        val snapshot = store.getSavedSnapshot()
        val restored = KuroNightDisplayAdapter.restoreDayDisplay(context, snapshot)
        store.clearSession()
        cachedNightActive = false
        val eventType = if (trigger == "owner_adb") "night_owner_reset" else "night_restored"
        KuroTelemetry.logEvent(
            context,
            eventType,
            mapOf("trigger" to trigger, "restored" to restored, "hadSnapshot" to (snapshot != null))
        )
        return restored
    }

    fun reconcileOnBoot(context: Context, config: NightConfig = NightConfig()) {
        val now = LocalTime.now()
        val inNight = NightSchedulePolicy.isWithinNightWindow(now.hour, now.minute, config)
        val store = KuroNightStore(context)
        if (inNight) {
            activateNight(context, trigger = "boot_reconcile", config = config)
        } else if (store.isNightActive) {
            restoreDay(context, trigger = "boot_reconcile")
        }
    }

    fun auditNightComplianceIfDue(context: Context, config: NightConfig = NightConfig()) {
        val nowMs = System.currentTimeMillis()
        val active = cachedNightActive ?: KuroNightStore(context).isNightActive.also { cachedNightActive = it }
        if (!active) return

        enforceBrightnessIfDue(context, nowMs, config)

        val prev = lastAuditMs.get()
        if (nowMs - prev < AUDIT_INTERVAL_MS) return
        if (!lastAuditMs.compareAndSet(prev, nowMs)) return

        val findings = KuroNightDisplayAdapter.detectOverridesOrTamper(context)
        if (findings.grayscaleTampered && !lastGrayscaleTamperLogged) {
            lastGrayscaleTamperLogged = true
            KuroTelemetry.logEvent(
                context,
                "night_manual_tamper",
                mapOf("setting" to "grayscale_disabled")
            )
        }
        if (findings.extraDimTampered && !lastExtraDimTamperLogged) {
            lastExtraDimTamperLogged = true
            KuroTelemetry.logEvent(
                context,
                "night_manual_tamper",
                mapOf("setting" to "extra_dim_disabled")
            )
        }
    }

    private fun enforceBrightnessIfDue(context: Context, nowMs: Long, config: NightConfig) {
        val prev = lastEnforceMs.get()
        if (nowMs - prev < BRIGHTNESS_ENFORCE_INTERVAL_MS) return
        if (!lastEnforceMs.compareAndSet(prev, nowMs)) return
        val overridden = KuroNightDisplayAdapter.enforceNightBrightness(context, config) ?: return
        if (overridden != lastLoggedBrightness) {
            lastLoggedBrightness = overridden
            KuroTelemetry.logEvent(
                context,
                "night_brightness_reverted",
                mapOf("brightness" to overridden)
            )
        }
    }
}
