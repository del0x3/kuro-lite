package com.kuro.lite.feature.guard.domain

interface AllowedAppsRepository {
    fun getAllowedPackages(): Set<String>
    fun isAllowed(packageName: String): Boolean
    fun isSnapshotInitialized(): Boolean
}

interface EmergencyRepository {
    fun activate(): Long
    fun clear()
    fun remainingMs(): Long
    fun isActive(): Boolean
    fun formatCountdown(ms: Long): String
}

interface RemovalCooldownRepository {
    fun handleRemovalRequest(): RemovalDecision
    fun cancelRequest()
    fun statusRemainingMs(): Long?
    fun formatRemaining(ms: Long): String
}
