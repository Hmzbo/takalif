package app.takalif

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Trust promises that are easy to regress silently:
 * - Android Auto Backup is off; the user owns exports via the system file picker.
 * - No network permission is requested (an unused WorkManager dependency used
 *   to merge ACCESS_NETWORK_STATE / FOREGROUND_SERVICE / WAKE_LOCK in).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppManifestTest {

    @Test
    fun backupIsDisabledAndNoNetworkPermissionIsRequested() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            "allowBackup must stay disabled so the ledger does not silently leave the device",
            0,
            context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP,
        )

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val permissions = packageInfo.requestedPermissions?.toSet().orEmpty()
        for (permission in listOf(
            Manifest.permission.INTERNET,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.FOREGROUND_SERVICE,
            Manifest.permission.WAKE_LOCK,
        )) {
            assertFalse("Unexpected permission: $permission", permission in permissions)
        }
    }
}
