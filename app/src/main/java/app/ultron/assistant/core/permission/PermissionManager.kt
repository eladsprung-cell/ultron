package app.ultron.assistant.core.permission

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PermissionManager @Inject constructor(@param:ApplicationContext private val context: Context) {

    fun status(permission: AppPermission): PermissionStatus = when {
        permission.stage > CURRENT_STAGE -> PermissionStatus.NOT_NEEDED_YET
        isGranted(permission) -> PermissionStatus.ON
        else -> PermissionStatus.OFF
    }

    fun isGranted(permission: AppPermission): Boolean = when {
        permission.runtime.isNotEmpty() ->
            permission.runtime.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        permission == AppPermission.INSTALL_UPDATES -> context.packageManager.canRequestPackageInstalls()
        // Not declared in the manifest yet, so Android cannot have granted them.
        else -> false
    }

    /** The system screen where this permission is switched on or off. */
    fun settingsIntent(permission: AppPermission): Intent = when (permission) {
        AppPermission.INSTALL_UPDATES -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri())
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
    }

    private fun packageUri() = "package:${context.packageName}".toUri()
}
