package com.kuro.lite.feature.guard.domain

data class AccessTargetFacts(
    val packageName: String?,
    val className: String?,
    val visibleTexts: Set<String> = emptySet(),
    val settingsViewIds: Set<String> = emptySet()
)

class AccessTargetResolver(
    private val settingsPackageName: String = ANDROID_SETTINGS_PACKAGE,
    private val ownServiceLabel: String = "KURO Lite",
    private val ownServiceDescription: String = ""
) {
    fun resolve(facts: AccessTargetFacts): AccessTarget? {
        val packageName = facts.packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val className = facts.className.orEmpty()
        val hasOwnLabel = facts.visibleTexts.any {
            it.contains("KURO", ignoreCase = true) || it.equals(ownServiceLabel, ignoreCase = true)
        }

        // Защита от удаления приложения через Package Installer или Device Admin
        val hasUninstallPromptText = facts.visibleTexts.any { visible ->
            UNINSTALL_TEXT_MARKERS.any { marker -> visible.contains(marker, ignoreCase = true) }
        }
        if (hasOwnLabel && (
                (packageName in PACKAGE_INSTALLER_PACKAGES &&
                    (className.contains("Uninstall", ignoreCase = true) || hasUninstallPromptText)) ||
                (packageName == settingsPackageName && className.contains("DeviceAdminAdd", ignoreCase = true))
            )) {
            return AccessTarget.KuroRemovalScreen
        }

        // Защита настроек выбора браузера / приложений по умолчанию в PermissionController (Android 12-16)
        if (packageName in PERMISSION_CONTROLLER_PACKAGES) {
            val isDefaultRoleUi = DEFAULT_ROLE_CLASS_MARKERS.any {
                className.contains(it, ignoreCase = true)
            } || facts.visibleTexts.any { visible ->
                DEFAULT_ROLE_TEXT_MARKERS.any { marker -> visible.contains(marker, ignoreCase = true) }
            }
            return if (isDefaultRoleUi) AccessTarget.AppManagementScreen else AccessTarget.App(packageName)
        }

        if (packageName != settingsPackageName) {
            return AccessTarget.App(packageName)
        }

        // Защита от отключения службы доступности
        if (isKuroAccessibilityDetail(className, facts.visibleTexts)) {
            return AccessTarget.KuroAccessibilityScreen
        }

        if (isAccessibilityManagementClass(className)) {
            return AccessTarget.AccessibilityServicesScreen
        }

        // Защита от остановки, очистки данных, смены Private DNS / VPN / браузера / Secure Folder
        val hasProtectedText = facts.visibleTexts.any { visible ->
            PROTECTED_SETTINGS_TEXT_MARKERS.any { marker -> visible.contains(marker, ignoreCase = true) }
        }
        if (
            APP_MANAGEMENT_CLASS_MARKERS.any { className.contains(it, ignoreCase = true) } ||
            facts.settingsViewIds.any { it in APP_MANAGEMENT_VIEW_IDS } ||
            hasProtectedText
        ) {
            return AccessTarget.AppManagementScreen
        }

        return AccessTarget.App(packageName)
    }

    private fun isKuroAccessibilityDetail(
        className: String,
        visibleTexts: Set<String>
    ): Boolean {
        val hasOwnLabel = visibleTexts.any { it.contains("KURO", ignoreCase = true) || it.equals(ownServiceLabel, ignoreCase = true) }
        val hasOwnDescription =
            ownServiceDescription.isNotBlank() &&
                visibleTexts.any { it.equals(ownServiceDescription, ignoreCase = true) }

        return hasOwnDescription ||
            (hasOwnLabel && isAccessibilityDetailsClass(className))
    }

    private fun isAccessibilityManagementClass(className: String): Boolean =
        ACCESSIBILITY_MANAGEMENT_CLASS_MARKERS.any {
            className.contains(it, ignoreCase = true)
        }

    private fun isAccessibilityDetailsClass(className: String): Boolean =
        ACCESSIBILITY_DETAILS_CLASS_MARKERS.any {
            className.contains(it, ignoreCase = true)
        }

    companion object {
        const val ANDROID_SETTINGS_PACKAGE = "com.android.settings"

        val PACKAGE_INSTALLER_PACKAGES = setOf(
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.samsung.android.packageinstaller"
        )

        val PERMISSION_CONTROLLER_PACKAGES = setOf(
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller"
        )

        private val UNINSTALL_TEXT_MARKERS = setOf(
            "uninstall", "удалить", "видалити"
        )

        private val DEFAULT_ROLE_CLASS_MARKERS = setOf(
            "DefaultApp", "ManageDefaultApps", "RoleSettings", "Role", "DefaultBrowser"
        )

        private val DEFAULT_ROLE_TEXT_MARKERS = setOf(
            "приложения по умолчанию", "програми за замовчуванням", "default apps",
            "приложение браузера", "програма браузера", "додаток браузера",
            "браузер за замовчуванням", "browser app"
        )

        private val APP_MANAGEMENT_CLASS_MARKERS = setOf(
            "ManageApplications", "InstalledAppDetails", "AppInfoDashboard",
            "ApplicationSettings", "ApplicationDetails", "ApplicationManager",
            "AppManager", "ResetAppPreferences", "DeviceAdminSettings", "DeviceAdminList",
            "PrivateDns", "VpnSettings", "VpnManagement", "DefaultApp",
            "ManageDefaultApps", "RoleSettings", "DefaultBrowser",
            "SecureFolder", "KnoxSecureFolder"
        )

        private val PROTECTED_SETTINGS_TEXT_MARKERS = setOf(
            "private dns", "персональный dns", "приватний dns", "private dns provider",
            "приложения по умолчанию", "програми за замовчуванням", "default apps",
            "приложение браузера", "програма браузера", "додаток браузера",
            "браузер за замовчуванням", "browser app",
            "защищенная папка", "захищена папка", "secure folder"
        )

        private val APP_MANAGEMENT_VIEW_IDS = setOf(
            "com.android.settings:id/apps_list",
            "com.android.settings:id/search_app_list_menu",
            "com.android.settings:id/uninstall_button",
            "com.android.settings:id/forcestop_button"
        )

        private val ACCESSIBILITY_MANAGEMENT_CLASS_MARKERS = setOf(
            "AccessibilitySettingsActivity",
            "AccessibilityDetailsSettingsActivity",
            "InstalledAccessibilityService",
            "AccessibilityServices"
        )

        private val ACCESSIBILITY_DETAILS_CLASS_MARKERS = setOf(
            "AccessibilityDetailsSettingsActivity",
            "InstalledAccessibilityService"
        )
    }
}
