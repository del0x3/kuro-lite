package com.kuro.lite.feature.guard.data

import android.content.Context
import android.content.SharedPreferences
import com.kuro.lite.feature.guard.domain.EmergencyRepository
import java.util.Locale

/**
 * Manages KURO's classic 5-minute Emergency Mode cooldown window.
 * Self-protection settings remain strictly locked while Emergency Mode is active.
 */
class EmergencyStore internal constructor(
    private val preferences: SharedPreferences,
    private val nowMs: () -> Long = System::currentTimeMillis
) : EmergencyRepository {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    )

    override fun activate(): Long {
        val until = nowMs() + DURATION_MS
        preferences.edit()
            .putLong(KEY_EMERGENCY_UNTIL_MS, until)
            .commit()
        return until
    }

    override fun clear() {
        preferences.edit()
            .remove(KEY_EMERGENCY_UNTIL_MS)
            .commit()
    }

    override fun remainingMs(): Long {
        val until = preferences.getLong(KEY_EMERGENCY_UNTIL_MS, 0L)
        if (until <= 0L) return 0L
        val remaining = until - nowMs()
        if (remaining <= 0L || remaining > DURATION_MS) {
            clear()
            return 0L
        }
        return remaining
    }

    override fun isActive(): Boolean = remainingMs() > 0L

    override fun formatCountdown(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    companion object {
        private const val PREFERENCES_NAME = "emergency_guard"
        private const val KEY_EMERGENCY_UNTIL_MS = "emergency_until_ms"
        const val DURATION_MS = 5L * 60L * 1000L
    }
}
