package app.ultron.assistant.core.permission

import android.app.KeyguardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import app.ultron.assistant.core.action.DeviceState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidDeviceState @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val permissions: PermissionManager,
    private val unlocker: Unlocker,
) : DeviceState {

    override fun isGranted(permission: AppPermission) = permissions.isGranted(permission)

    override fun isOnline(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    override fun isLocked() = context.getSystemService(KeyguardManager::class.java).isDeviceLocked

    override suspend fun unlock() = unlocker.unlock()

    /** Android's Advanced Protection mode blocks parts of Ultron. It exists since Android 16. */
    fun isAdvancedProtectionOn(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled == true
}
