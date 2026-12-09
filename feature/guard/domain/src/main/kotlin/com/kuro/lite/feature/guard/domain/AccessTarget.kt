package com.kuro.lite.feature.guard.domain

sealed interface AccessTarget {
    data class App(val packageName: String) : AccessTarget
    data class Telegram(val surface: TelegramSurface) : AccessTarget
    data object AccessibilityServicesScreen : AccessTarget
    data object KuroAccessibilityScreen : AccessTarget
    data object AppManagementScreen : AccessTarget
    data object KuroRemovalScreen : AccessTarget
}

enum class AllowReason {
    NORMAL
}

enum class DenyReason {
    SELF_PROTECTION,
    NOT_ALLOWLISTED,
    MANDATORY_BLOCKED,
    TELEGRAM_CHANNEL_RESTRICTED
}

sealed interface AccessDecision {
    data class Allow(val reason: AllowReason = AllowReason.NORMAL) : AccessDecision
    data class Deny(val reason: DenyReason) : AccessDecision
}
