package app.ultron.assistant.core.permission

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import app.ultron.assistant.core.messages.notificationService
import app.ultron.assistant.core.phone.UltronAccessibilityService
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
        // Before Android 17 every app may use the home network.
        permission == AppPermission.LOCAL_NETWORK && Build.VERSION.SDK_INT < 37 -> true
        // "Only these photos" also counts. Then only those are found.
        permission == AppPermission.PHOTOS -> permission.runtime.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        permission.runtime.isNotEmpty() ->
            permission.runtime.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        permission == AppPermission.INSTALL_UPDATES -> context.packageManager.canRequestPackageInstalls()
        permission == AppPermission.NOTIFICATIONS -> notifications.areNotificationsEnabled()
        permission == AppPermission.EXACT_ALARMS -> context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        permission == AppPermission.BATTERY ->
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        permission == AppPermission.ACCESSIBILITY -> isAccessibilityOn()
        permission == AppPermission.DO_NOT_DISTURB -> notifications.isNotificationPolicyAccessGranted
        permission == AppPermission.SYSTEM_SETTINGS -> Settings.System.canWrite(context)
        permission == AppPermission.NOTIFICATION_ACCESS -> notifications.isNotificationListenerAccessGranted(notificationService(context))
        permission == AppPermission.USAGE -> context.getSystemService(android.app.AppOpsManager::class.java).unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName) == android.app.AppOpsManager.MODE_ALLOWED
        permission == AppPermission.OVERLAY -> Settings.canDrawOverlays(context)
        permission == AppPermission.FULL_SCREEN ->
            // Either one is enough, see openOverLock.
            Settings.canDrawOverlays(context) || fullScreenSwitch()
        permission == AppPermission.LOCATION_ALWAYS -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        // Not declared in the manifest yet, so Android cannot have granted them.
        else -> false
    }

    /** Android's own switch, which can go off by itself. */
    fun fullScreenSwitch() = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent()

    /** The system screen where this permission is switched on or off. */
    fun settingsIntent(permission: AppPermission): Intent = when (permission) {
        AppPermission.INSTALL_UPDATES -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri())
        AppPermission.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        AppPermission.EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri())
        AppPermission.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri())
        AppPermission.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        AppPermission.DO_NOT_DISTURB -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        AppPermission.SYSTEM_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri())
        AppPermission.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, notificationService(context).flattenToString())
        AppPermission.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        AppPermission.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri())
        AppPermission.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri())
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
        }
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
    }

    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun isAccessibilityOn(): Boolean {
        val mine = ComponentName(context, UltronAccessibilityService::class.java)
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun packageUri() = "package:${context.packageName}".toUri()
}
