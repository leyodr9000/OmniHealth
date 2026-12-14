package com.omnihealth.app

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HealthConnectRationaleManifestTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun packagedSdkAndPermissionContractStaysWithinTheDeclaredScope() {
        val packageInfo = getPackageInfoWithPermissions()
        val appInfo = requireNotNull(packageInfo.applicationInfo)
        val permissions = packageInfo.requestedPermissions.orEmpty().toSet()

        assertEquals(26, appInfo.minSdkVersion)
        assertEquals(35, appInfo.targetSdkVersion)
        assertTrue(permissions.contains("android.permission.ACTIVITY_RECOGNITION"))
        assertTrue(permissions.contains("android.permission.health.READ_STEPS"))
        assertTrue(permissions.contains("android.permission.health.READ_SLEEP"))
        assertFalse("Packaged app should not request INTERNET", permissions.contains("android.permission.INTERNET"))
    }

    @Test
    fun legacyRationaleActionResolvesToExportedRationaleActivity() {
        val intent = Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE")
            .setPackage(context.packageName)
        val matches = context.packageManager.queryIntentActivities(intent, 0)

        assertTrue(matches.any { it.activityInfo.name == HealthConnectRationaleActivity::class.java.name })
        val activity = getActivityInfoCompat(
            android.content.ComponentName(context, HealthConnectRationaleActivity::class.java),
        )
        assertTrue(activity.exported)
    }

    @Test
    fun modernHealthPermissionsUsageRouteIsProtectedAliasToRationaleActivity() {
        val intent = Intent("android.intent.action.VIEW_PERMISSION_USAGE")
            .addCategory("android.intent.category.HEALTH_PERMISSIONS")
            .setPackage(context.packageName)
        val matches = context.packageManager.queryIntentActivities(intent, 0)
        val aliases = matches.filter { it.activityInfo.name.endsWith("HealthConnectRationaleActivityAlias") }
        val alias = aliases.singleOrNull()

        assertEquals(1, aliases.size)
        assertNotNull(alias)
        assertTrue(alias!!.activityInfo.exported)
        assertEquals("android.permission.START_VIEW_PERMISSION_USAGE", alias.activityInfo.permission)
        val aliasName = "${context.packageName}.HealthConnectRationaleActivityAlias"
        val target = getActivityInfoCompat(android.content.ComponentName(context.packageName, aliasName))
        assertEquals(HealthConnectRationaleActivity::class.java.name, target.targetActivity)
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoWithPermissions(): android.content.pm.PackageInfo =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }

    @Suppress("DEPRECATION")
    private fun getActivityInfoCompat(componentName: android.content.ComponentName): android.content.pm.ActivityInfo =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getActivityInfo(componentName, PackageManager.ComponentInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getActivityInfo(componentName, 0)
        }
}
