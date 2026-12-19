package com.kuro.lite.feature.night.data

import android.content.Context
import android.provider.Settings
import com.kuro.lite.feature.night.domain.DisplaySnapshot
import com.kuro.lite.feature.night.domain.NightConfig
import com.kuro.lite.feature.night.domain.NightSchedulePolicy

data class NightAuditFindings(
    val brightnessOverride: Int?,
    val grayscaleTampered: Boolean,
    val extraDimTampered: Boolean
)

/**
 * Reads and writes Samsung One UI / Android system display settings for KURO Night.
 */
object KuroNightDisplayAdapter {

    fun readSnapshot(context: Context): DisplaySnapshot {
        val cr = context.contentResolver
        val brightnessMode = readSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 1)
        val brightness = readSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        val daltonizerEnabled = readSecureInt(cr, "accessibility_display_daltonizer_enabled", 0)
        val daltonizerMode = readSecureInt(cr, "accessibility_display_daltonizer", 0)
        val extraDimEnabled = readSecureInt(cr, "reduce_bright_colors_activated", 0)
        val extraDimLevel = readSecureInt(cr, "reduce_bright_colors_level", 50)
        return DisplaySnapshot(
            brightnessMode = brightnessMode,
            brightness = brightness,
            daltonizerEnabled = daltonizerEnabled,
            daltonizerMode = daltonizerMode,
            extraDimEnabled = extraDimEnabled,
            extraDimLevel = extraDimLevel
        )
    }

    fun applyNightDisplay(context: Context, config: NightConfig = NightConfig()): Boolean {
        val cr = context.contentResolver
        var ok = true
        ok = writeSecureInt(cr, "accessibility_display_daltonizer", 0) && ok
        ok = writeSecureInt(cr, "accessibility_display_daltonizer_enabled", 1) && ok
        ok = writeSecureInt(
            cr,
            "reduce_bright_colors_level",
            NightSchedulePolicy.clampSafeExtraDimLevel(config.nightExtraDimLevel)
        ) && ok
        ok = writeSecureInt(cr, "reduce_bright_colors_persist_across_reboots", 1) && ok
        ok = writeSecureInt(cr, "reduce_bright_colors_activated", 1) && ok

        ok = writeSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) && ok
        ok = writeSystemInt(
            cr,
            Settings.System.SCREEN_BRIGHTNESS,
            NightSchedulePolicy.clampSafeNightBrightness(config.nightBrightness)
        ) && ok
        return ok
    }

    /**
     * Rolls back a manual brightness increase / auto-brightness during night.
     * Returns the overridden brightness when a rollback happened, otherwise null.
     */
    fun enforceNightBrightness(context: Context, config: NightConfig = NightConfig()): Int? {
        val cr = context.contentResolver
        val mode = readSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        val brightness = readSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS, 1)
        if (!NightSchedulePolicy.shouldRevertBrightness(mode, brightness, config)) return null
        writeSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        writeSystemInt(
            cr,
            Settings.System.SCREEN_BRIGHTNESS,
            NightSchedulePolicy.clampSafeNightBrightness(config.nightBrightness)
        )
        return brightness
    }

    fun restoreDayDisplay(context: Context, snapshot: DisplaySnapshot?): Boolean {
        val cr = context.contentResolver
        val target = snapshot ?: DisplaySnapshot(
            brightnessMode = 1,
            brightness = 128,
            daltonizerEnabled = 0,
            daltonizerMode = 0,
            extraDimEnabled = 0,
            extraDimLevel = 50
        )
        var ok = true
        ok = writeSecureInt(cr, "accessibility_display_daltonizer_enabled", target.daltonizerEnabled) && ok
        ok = writeSecureInt(cr, "accessibility_display_daltonizer", target.daltonizerMode) && ok
        ok = writeSecureInt(cr, "reduce_bright_colors_activated", target.extraDimEnabled) && ok
        ok = writeSecureInt(cr, "reduce_bright_colors_level", target.extraDimLevel) && ok
        ok = writeSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, target.brightnessMode) && ok
        ok = writeSystemInt(
            cr,
            Settings.System.SCREEN_BRIGHTNESS,
            target.brightness.coerceIn(1, 255)
        ) && ok
        return ok
    }

    fun detectOverridesOrTamper(context: Context): NightAuditFindings {
        val cr = context.contentResolver
        val brightness = readSystemInt(cr, Settings.System.SCREEN_BRIGHTNESS, 1)
        val daltonizerEnabled = readSecureInt(cr, "accessibility_display_daltonizer_enabled", 1)
        val extraDimEnabled = readSecureInt(cr, "reduce_bright_colors_activated", 1)
        return NightAuditFindings(
            brightnessOverride = brightness.takeIf { it > 20 },
            grayscaleTampered = daltonizerEnabled == 0,
            extraDimTampered = extraDimEnabled == 0
        )
    }

    private fun readSystemInt(cr: android.content.ContentResolver, key: String, default: Int): Int = try {
        Settings.System.getInt(cr, key, default)
    } catch (_: Exception) {
        default
    }

    private fun readSecureInt(cr: android.content.ContentResolver, key: String, default: Int): Int = try {
        Settings.Secure.getInt(cr, key, default)
    } catch (_: Exception) {
        default
    }

    private fun writeSystemInt(cr: android.content.ContentResolver, key: String, value: Int): Boolean = try {
        Settings.System.putInt(cr, key, value)
    } catch (_: Exception) {
        false
    }

    private fun writeSecureInt(cr: android.content.ContentResolver, key: String, value: Int): Boolean = try {
        Settings.Secure.putInt(cr, key, value)
    } catch (_: Exception) {
        false
    }
}
