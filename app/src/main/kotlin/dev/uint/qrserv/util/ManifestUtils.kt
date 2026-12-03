package dev.uint.qrserv.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object ManifestUtils {
    /**
     * Whether this build's manifest declares MANAGE_EXTERNAL_STORAGE; StripPermissionTask in
     * app/build.gradle.kts removes it from some builds.
     */
    fun hasManageExternalStorageInManifest(context: Context): Boolean {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        return packageInfo.requestedPermissions
            ?.contains("android.permission.MANAGE_EXTERNAL_STORAGE") == true
    }

    /**
     * Whether this build can use Direct Access Mode. Android 10 and earlier don't need
     * MANAGE_EXTERNAL_STORAGE, so the manifest doesn't matter there.
     */
    fun isDirectAccessModeEligible(context: Context): Boolean =
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q || hasManageExternalStorageInManifest(context)
}
