package com.kuro.lite.feature.guard.domain

object AccessPolicy {
    fun evaluate(
        target: AccessTarget,
        allowedApps: Set<String>,
        emergencyActive: Boolean = false
    ): AccessDecision {
        // Step 1: Self-protection is ALWAYS enforced, even during Emergency Mode.
        if (
            target == AccessTarget.AccessibilityServicesScreen ||
            target == AccessTarget.KuroAccessibilityScreen ||
            target == AccessTarget.AppManagementScreen ||
            target == AccessTarget.KuroRemovalScreen
        ) {
            return AccessDecision.Deny(DenyReason.SELF_PROTECTION)
        }

        // Step 2: Hard adult/NSFW gateways, browsers, Tor & Secure Folder remain locked even in Emergency.
        if (target is AccessTarget.App && target.packageName in InstalledAppsSnapshotPolicy.adultAndNsfwGatewayPackages) {
            return AccessDecision.Deny(DenyReason.MANDATORY_BLOCKED)
        }

        // Step 3: Temporary 5-minute Emergency Mode pass for non-blocked utility apps and Telegram.
        if (emergencyActive) {
            return AccessDecision.Allow()
        }

        // Step 4: Telegram channels/search/webview guard.
        if (target is AccessTarget.Telegram) {
            if (TelegramUiClassifier.PACKAGE !in allowedApps) {
                return AccessDecision.Deny(DenyReason.NOT_ALLOWLISTED)
            }
            if (target.surface in setOf(
                    TelegramSurface.DISCOVERY,
                    TelegramSurface.BROADCAST,
                    TelegramSurface.WEBVIEW,
                    TelegramSurface.UNCERTAIN_SEARCH
                )
            ) {
                return AccessDecision.Deny(DenyReason.TELEGRAM_CHANNEL_RESTRICTED)
            }
            return AccessDecision.Allow()
        }

        // Step 5: Mandatory YouTube/food-delivery/blocked-game blocks & immutable allowlist.
        val app = target as? AccessTarget.App ?: return AccessDecision.Allow()
        if (
            app.packageName in InstalledAppsSnapshotPolicy.youtubePackages ||
            app.packageName in InstalledAppsSnapshotPolicy.foodDeliveryPackages ||
            app.packageName in InstalledAppsSnapshotPolicy.blockedGamePackages
        ) {
            return AccessDecision.Deny(DenyReason.MANDATORY_BLOCKED)
        }
        if (app.packageName !in allowedApps) {
            return AccessDecision.Deny(DenyReason.NOT_ALLOWLISTED)
        }

        return AccessDecision.Allow()
    }
}
