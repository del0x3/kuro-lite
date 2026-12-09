package com.kuro.lite.feature.guard.data

import android.content.Context
import android.content.SharedPreferences
import com.kuro.lite.feature.guard.domain.AllowedAppsRepository

class AllowedAppsStore internal constructor(
    private val preferences: SharedPreferences,
    private val ownPackageName: String,
    private val installedSnapshot: () -> Set<String>
) : AllowedAppsRepository {
    constructor(context: Context, ownPackageName: String = "com.kuro.lite") : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
        ownPackageName,
        InstalledAppsSnapshot(context.packageManager, ownPackageName)::read
    )

    @Volatile private var cachedAllowed: Set<String>? = null

    init {
        migrateAndInitialize()
    }

    override fun getAllowedPackages(): Set<String> {
        cachedAllowed?.let { return it }
        val loaded = preferences.getStringSet(ALLOWED_PACKAGES_KEY, emptySet())
            .orEmpty()
            .toSet() + requiredPackages()
        cachedAllowed = loaded
        return loaded
    }

    override fun isAllowed(packageName: String): Boolean =
        packageName in getAllowedPackages()

    override fun isSnapshotInitialized(): Boolean =
        preferences.getBoolean(INSTALLED_SNAPSHOT_INITIALIZED_KEY, false)

    private fun migrateAndInitialize() {
        val stored = preferences.getStringSet(ALLOWED_PACKAGES_KEY, null)?.toSet()
        val needsSnapshot = stored == null || !preferences.getBoolean(INSTALLED_SNAPSHOT_INITIALIZED_KEY, false)
        val normalized = (if (needsSnapshot) installedSnapshot() else stored.orEmpty()) + requiredPackages()

        if (needsSnapshot || stored != normalized) {
            preferences.edit()
                .putStringSet(ALLOWED_PACKAGES_KEY, normalized)
                .putBoolean(INSTALLED_SNAPSHOT_INITIALIZED_KEY, true)
                .apply()
        }
        cachedAllowed = normalized
    }

    private fun requiredPackages(): Set<String> = setOf(
        ownPackageName,
        "com.kuro.launcher",
        "android",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.google.android.captiveportallogin",
        "com.android.captiveportallogin",
        "com.android.wifi.dialog",
        "com.android.vending"
    )

    companion object {
        private const val PREFERENCES_NAME = "app_guard"
        private const val ALLOWED_PACKAGES_KEY = "allowed_packages"
        private const val INSTALLED_SNAPSHOT_INITIALIZED_KEY = "installed_snapshot_initialized"
    }
}
