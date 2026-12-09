package com.kuro.lite.feature.guard.data

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.kuro.lite.feature.guard.domain.InstalledAppsSnapshotPolicy

internal class InstalledAppsSnapshot(
    private val packageManager: PackageManager,
    private val ownPackageName: String
) {
    @Suppress("DEPRECATION")
    fun read(): Set<String> {
        val installed = packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        val queryFlags = PackageManager.MATCH_ALL or PackageManager.MATCH_DISABLED_COMPONENTS
        val declaredBrowsers = mutableSetOf<String>()
        val genericWebHandlers = mutableSetOf<String>()

        val browserLauncher = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
        packageManager.queryIntentActivities(browserLauncher, queryFlags)
            .mapTo(declaredBrowsers) { it.activityInfo.packageName }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchablePackages = packageManager.queryIntentActivities(launcherIntent, queryFlags)
            .map { it.activityInfo.packageName }.toSet()

        for (scheme in listOf("http", "https")) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://kuro.invalid/"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            packageManager.queryIntentActivities(webIntent, queryFlags)
                .mapTo(genericWebHandlers) { it.activityInfo.packageName }
        }

        val browsers = InstalledAppsSnapshotPolicy.browserPackages(
            declaredBrowsers, launchablePackages, genericWebHandlers
        )
        return InstalledAppsSnapshotPolicy.basePackages(installed, browsers, ownPackageName)
    }
}
