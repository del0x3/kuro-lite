package com.kuro.lite.feature.night.data

import android.content.Context
import android.content.SharedPreferences
import com.kuro.lite.feature.night.domain.DisplaySnapshot

/**
 * Persists KURO Night active state and the pre-night daytime display snapshot.
 */
class KuroNightStore internal constructor(
    private val preferences: SharedPreferences
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    var isNightActive: Boolean
        get() = preferences.getBoolean(KEY_NIGHT_ACTIVE, false)
        set(value) {
            preferences.edit().putBoolean(KEY_NIGHT_ACTIVE, value).commit()
        }

    var lastActivatedAtMs: Long
        get() = preferences.getLong(KEY_LAST_ACTIVATED_MS, 0L)
        set(value) {
            preferences.edit().putLong(KEY_LAST_ACTIVATED_MS, value).commit()
        }

    fun getSavedSnapshot(): DisplaySnapshot? {
        if (!preferences.getBoolean(KEY_HAS_SNAPSHOT, false)) return null
        return DisplaySnapshot(
            brightnessMode = preferences.getInt(KEY_SNAP_BRIGHTNESS_MODE, 1),
            brightness = preferences.getInt(KEY_SNAP_BRIGHTNESS, 128),
            daltonizerEnabled = preferences.getInt(KEY_SNAP_DALTONIZER_ENABLED, 0),
            daltonizerMode = preferences.getInt(KEY_SNAP_DALTONIZER_MODE, 0),
            extraDimEnabled = preferences.getInt(KEY_SNAP_EXTRA_DIM_ENABLED, 0),
            extraDimLevel = preferences.getInt(KEY_SNAP_EXTRA_DIM_LEVEL, 50)
        )
    }

    fun saveSnapshotIfAbsent(snapshot: DisplaySnapshot) {
        if (isNightActive && preferences.getBoolean(KEY_HAS_SNAPSHOT, false)) return
        preferences.edit()
            .putBoolean(KEY_HAS_SNAPSHOT, true)
            .putInt(KEY_SNAP_BRIGHTNESS_MODE, snapshot.brightnessMode)
            .putInt(KEY_SNAP_BRIGHTNESS, snapshot.brightness)
            .putInt(KEY_SNAP_DALTONIZER_ENABLED, snapshot.daltonizerEnabled)
            .putInt(KEY_SNAP_DALTONIZER_MODE, snapshot.daltonizerMode)
            .putInt(KEY_SNAP_EXTRA_DIM_ENABLED, snapshot.extraDimEnabled)
            .putInt(KEY_SNAP_EXTRA_DIM_LEVEL, snapshot.extraDimLevel)
            .commit()
    }

    fun clearSession() {
        preferences.edit()
            .putBoolean(KEY_NIGHT_ACTIVE, false)
            .remove(KEY_HAS_SNAPSHOT)
            .remove(KEY_SNAP_BRIGHTNESS_MODE)
            .remove(KEY_SNAP_BRIGHTNESS)
            .remove(KEY_SNAP_DALTONIZER_ENABLED)
            .remove(KEY_SNAP_DALTONIZER_MODE)
            .remove(KEY_SNAP_EXTRA_DIM_ENABLED)
            .remove(KEY_SNAP_EXTRA_DIM_LEVEL)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "kuro_night"
        private const val KEY_NIGHT_ACTIVE = "night_active"
        private const val KEY_LAST_ACTIVATED_MS = "last_activated_ms"
        private const val KEY_HAS_SNAPSHOT = "has_snapshot"
        private const val KEY_SNAP_BRIGHTNESS_MODE = "snap_brightness_mode"
        private const val KEY_SNAP_BRIGHTNESS = "snap_brightness"
        private const val KEY_SNAP_DALTONIZER_ENABLED = "snap_daltonizer_enabled"
        private const val KEY_SNAP_DALTONIZER_MODE = "snap_daltonizer_mode"
        private const val KEY_SNAP_EXTRA_DIM_ENABLED = "snap_extra_dim_enabled"
        private const val KEY_SNAP_EXTRA_DIM_LEVEL = "snap_extra_dim_level"
    }
}
