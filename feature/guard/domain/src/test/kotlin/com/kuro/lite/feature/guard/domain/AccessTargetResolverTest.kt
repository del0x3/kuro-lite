package com.kuro.lite.feature.guard.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccessTargetResolverTest {
    private val resolver = AccessTargetResolver(
        ownServiceLabel = "KURO Lite",
        ownServiceDescription = "Защита от отвлечения и контроль будильника"
    )

    @Test
    fun detectsKuroUninstallBothByActivityClassAndGenericDialogPrompt() {
        val byActivityClass = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.packageinstaller",
                className = "com.android.packageinstaller.UninstallerActivity",
                visibleTexts = setOf("KURO Lite")
            )
        )
        assertEquals(AccessTarget.KuroRemovalScreen, byActivityClass)

        val byGenericDialogUk = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.samsung.android.packageinstaller",
                className = "android.app.AlertDialog",
                visibleTexts = setOf("KURO Lite", "Видалити цю програму?")
            )
        )
        assertEquals(AccessTarget.KuroRemovalScreen, byGenericDialogUk)

        val byGenericDialogRu = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.packageinstaller",
                className = "android.app.AlertDialog",
                visibleTexts = setOf("KURO", "Удалить приложение?")
            )
        )
        assertEquals(AccessTarget.KuroRemovalScreen, byGenericDialogRu)

        val otherAppUninstall = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.packageinstaller",
                className = "com.android.packageinstaller.UninstallerActivity",
                visibleTexts = setOf("Spotify", "Uninstall")
            )
        )
        assertEquals(AccessTarget.App("com.google.android.packageinstaller"), otherAppUninstall)
    }

    @Test
    fun locksPermissionControllerDefaultBrowserRolesWhileAllowingRuntimeCameraPrompts() {
        val defaultAppsByClass = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.permissioncontroller",
                className = "com.android.permissioncontroller.role.ui.DefaultAppActivity"
            )
        )
        assertEquals(AccessTarget.AppManagementScreen, defaultAppsByClass)

        val defaultBrowserUk = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.permissioncontroller",
                className = "com.android.permissioncontroller.role.ui.RequestRoleActivity",
                visibleTexts = setOf("Програма браузера", "Браузер за замовчуванням")
            )
        )
        assertEquals(AccessTarget.AppManagementScreen, defaultBrowserUk)

        val runtimeCameraPrompt = resolver.resolve(
            AccessTargetFacts(
                packageName = "com.google.android.permissioncontroller",
                className = "com.android.permissioncontroller.permission.ui.GrantPermissionsActivity",
                visibleTexts = setOf("Allow KURO Lite to take pictures and record video?")
            )
        )
        assertEquals(AccessTarget.App("com.google.android.permissioncontroller"), runtimeCameraPrompt)
    }

    @Test
    fun detectsAccessibilityAppInfoDeviceAdminAndPrivateDnsScreens() {
        assertEquals(
            AccessTarget.KuroRemovalScreen,
            resolver.resolve(
                AccessTargetFacts(
                    packageName = "com.android.settings",
                    className = "com.android.settings.applications.specialaccess.deviceadmin.DeviceAdminAdd",
                    visibleTexts = setOf("KURO Lite", "Deactivate this device admin app")
                )
            )
        )
        assertEquals(
            AccessTarget.KuroAccessibilityScreen,
            resolver.resolve(
                AccessTargetFacts(
                    packageName = "com.android.settings",
                    className = "com.android.settings.SubSettings",
                    visibleTexts = setOf("Защита от отвлечения и контроль будильника")
                )
            )
        )
        assertEquals(
            AccessTarget.AccessibilityServicesScreen,
            resolver.resolve(
                AccessTargetFacts(
                    packageName = "com.android.settings",
                    className = "com.android.settings.accessibility.AccessibilitySettingsActivity"
                )
            )
        )
        assertEquals(
            AccessTarget.AppManagementScreen,
            resolver.resolve(
                AccessTargetFacts(
                    packageName = "com.android.settings",
                    className = "com.android.settings.SubSettings",
                    settingsViewIds = setOf("com.android.settings:id/forcestop_button")
                )
            )
        )
        assertEquals(
            AccessTarget.AppManagementScreen,
            resolver.resolve(
                AccessTargetFacts(
                    packageName = "com.android.settings",
                    className = "com.android.settings.SubSettings",
                    visibleTexts = setOf("Приватний DNS", "adult-filter-dns.cleanbrowsing.org")
                )
            )
        )
        assertNull(resolver.resolve(AccessTargetFacts(packageName = "   ", className = null)))
    }
}
