package com.kuro.lite

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.kuro.lite.feature.guard.domain.InstalledAppsSnapshotPolicy

class AllowedAppsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val cursor = MatrixCursor(arrayOf("package_name"))
        val app = context?.applicationContext as? KuroLiteApplication ?: return cursor
        val blockedAlways = InstalledAppsSnapshotPolicy.youtubePackages +
            InstalledAppsSnapshotPolicy.foodDeliveryPackages +
            InstalledAppsSnapshotPolicy.adultAndNsfwGatewayPackages +
            InstalledAppsSnapshotPolicy.blockedGamePackages
        val allowed = app.container.allowedAppsStore.getAllowedPackages() - blockedAlways
        for (pkg in allowed.sorted()) {
            cursor.addRow(arrayOf(pkg))
        }
        return cursor
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.dir/vnd.com.kuro.lite.allowedapps"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
