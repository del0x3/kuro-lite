package com.kuro.lite.feature.guard.data

import android.content.Context
import android.content.SharedPreferences
import com.kuro.lite.feature.guard.domain.RemovalCooldownRepository
import com.kuro.lite.feature.guard.domain.RemovalDecision

/**
 * Two-step Device Admin removal: first request registers, second one approves (owner-set cooldown is 0).
 */
class RemovalCooldownStore internal constructor(
    private val preferences: SharedPreferences,
    private val nowMs: () -> Long = System::currentTimeMillis
) : RemovalCooldownRepository {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    )

    override fun handleRemovalRequest(): RemovalDecision {
        val now = nowMs()
        val requestedAt = preferences.getLong(REMOVAL_REQUESTED_AT_MS_KEY, 0L)
        if (requestedAt <= 0L || now - requestedAt > WINDOW_MS || now < requestedAt) {
            preferences.edit()
                .putLong(REMOVAL_REQUESTED_AT_MS_KEY, now)
                .commit()
            return RemovalDecision.Requested(now + COOLDOWN_MS)
        }

        val elapsed = now - requestedAt
        if (elapsed < COOLDOWN_MS) {
            return RemovalDecision.Waiting(COOLDOWN_MS - elapsed)
        }

        preferences.edit()
            .remove(REMOVAL_REQUESTED_AT_MS_KEY)
            .commit()
        return RemovalDecision.Approved
    }

    override fun cancelRequest() {
        preferences.edit()
            .remove(REMOVAL_REQUESTED_AT_MS_KEY)
            .commit()
    }

    override fun statusRemainingMs(): Long? {
        val now = nowMs()
        val requestedAt = preferences.getLong(REMOVAL_REQUESTED_AT_MS_KEY, 0L)
        if (requestedAt <= 0L || now < requestedAt) return null
        val elapsed = now - requestedAt
        if (elapsed > WINDOW_MS) return null
        return if (elapsed >= COOLDOWN_MS) 0L else COOLDOWN_MS - elapsed
    }

    override fun formatRemaining(ms: Long): String {
        val totalMinutes = ms / 60_000L
        if (totalMinutes < 1L) return "< 1 мин"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "$hours ч $minutes мин" else "$minutes мин"
    }

    companion object {
        private const val PREFERENCES_NAME = "removal_guard"
        private const val REMOVAL_REQUESTED_AT_MS_KEY = "removal_requested_at_ms"
        const val COOLDOWN_MS = 0L
        const val WINDOW_MS = 48L * 60L * 60L * 1000L
    }
}
