package com.kuro.lite

import android.content.Context
import com.kuro.lite.feature.browser.data.BrowserPolicyLoader
import com.kuro.lite.feature.browser.domain.BrowserPolicy
import com.kuro.lite.feature.guard.data.AllowedAppsStore
import com.kuro.lite.feature.guard.data.EmergencyStore
import com.kuro.lite.feature.guard.data.RemovalCooldownStore
import com.kuro.lite.feature.guard.domain.AccessDecision
import com.kuro.lite.feature.guard.domain.AccessPolicy
import com.kuro.lite.feature.guard.domain.AccessTarget
import com.kuro.lite.feature.ritual.data.ToothbrushAlarmStore

/**
 * Manual DI composition root for KURO Lite's micro-modular monolith.
 */
class KuroAppContainer(context: Context) {
    val allowedAppsStore = AllowedAppsStore(context, context.packageName)
    val emergencyStore = EmergencyStore(context)
    val removalCooldownStore = RemovalCooldownStore(context)
    val browserPolicy: BrowserPolicy = BrowserPolicyLoader.loadDefault()
    val toothbrushAlarmStore = ToothbrushAlarmStore(context)

    fun isAppAllowed(packageName: String): Boolean =
        AccessPolicy.evaluate(
            target = AccessTarget.App(packageName),
            allowedApps = allowedAppsStore.getAllowedPackages(),
            emergencyActive = emergencyStore.isActive()
        ) is AccessDecision.Allow
}
