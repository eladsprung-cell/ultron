package app.ultron.assistant.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.permission.AndroidDeviceState
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.permission.PermissionStatus
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.Setup
import app.ultron.assistant.core.update.Release
import app.ultron.assistant.core.update.UpdateRepository
import app.ultron.assistant.core.update.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PermissionsUi(
    val statuses: Map<AppPermission, PermissionStatus>,
    val advancedProtection: Boolean,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val permissionManager: PermissionManager,
    private val device: AndroidDeviceState,
    private val updates: UpdateRepository,
    keys: ApiKeyStore,
    private val setup: Setup,
) : ViewModel() {
    fun openSetup() = setup.show()

    private val mutablePermissions = MutableStateFlow(readPermissions())
    val permissions: StateFlow<PermissionsUi> = mutablePermissions
    val update: StateFlow<UpdateState> = updates.state
    val hasKey: StateFlow<Boolean> = keys.hasKey

    init {
        if (updates.state.value == UpdateState.NotChecked) checkForUpdate()
    }

    /** Android does not announce these changes, so screens ask again whenever they are shown. */
    fun refreshPermissions() {
        mutablePermissions.value = readPermissions()
    }

    fun checkForUpdate() {
        viewModelScope.launch { updates.check() }
    }

    fun download(release: Release) {
        viewModelScope.launch { updates.download(release) }
    }

    fun settingsIntent(permission: AppPermission): Intent = permissionManager.settingsIntent(permission)
    fun installIntent(apk: File): Intent = updates.installIntent(apk)

    private fun readPermissions() = PermissionsUi(
        statuses = AppPermission.entries.associateWith(permissionManager::status),
        advancedProtection = device.isAdvancedProtectionOn(),
    )
}
