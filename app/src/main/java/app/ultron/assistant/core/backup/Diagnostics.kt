package app.ultron.assistant.core.backup

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.Speed
import app.ultron.assistant.core.offline.ModelState
import app.ultron.assistant.core.offline.ModelStore
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.isDefaultAssistant
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * The text of "Send Feedback". It is built from a fixed list of harmless facts, so a key, a message or
 * a name cannot slip in. The user reads it before copying.
 */
class Diagnostics @Inject constructor(
    @param:ApplicationContext private val context: Context, private val permissions: PermissionManager, private val settings: SettingsStore,
    private val models: ModelStore, private val key: ApiKeyStore, private val helper: app.ultron.assistant.core.helper.HelperMemory, private val requests: app.ultron.assistant.core.control.RequestCounter,
    private val wake: app.ultron.assistant.core.wake.Wake,
) {
    suspend fun text(): String {
        val now = settings.current()
        return buildString {
            appendLine("Ultron ${BuildConfig.VERSION_NAME}")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${models.memory} GB")
            appendLine("Language: ${context.resources.configuration.locales[0].language}, speech: ${now.speechLanguage}, text size: ${context.resources.configuration.fontScale}")
            appendLine("Gemini key: ${if (key.hasKey.value) "saved" else "none"}, answers: ${now.thinkWith}, listening: ${now.hearWith}")
            appendLine("Downloaded: ${models.state.value.filterValues { it == ModelState.Ready }.keys.joinToString().ifEmpty { "nothing" }}")
            appendLine("Wake word: ${if (now.wakeOn) "on, sensitivity ${now.wakeSensitivity}" else "off"}, listening ${wake.how}, default assistant: ${isDefaultAssistant(context)}, chosen in the settings: ${context.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)}")
            AppPermission.entries.groupBy { permissions.status(it) }.forEach { (status, all) -> appendLine("Permissions $status: ${all.joinToString()}") }
            appendLine("Android's full screen switch: ${if (permissions.fullScreenSwitch()) "on" else "off"}")
            if (now.helperOn) helper.numbers.value.let { appendLine("Screen helper today: ${it.screens} screens, ${it.average} ms each, ${it.shown} offers, ${it.accepted} accepted, ${it.automatic} automatic requests") }
            appendLine("Requests to Gemini today: ${requests.today.value}")
            val memory = android.app.ActivityManager.MemoryInfo().also(context.getSystemService(android.app.ActivityManager::class.java)::getMemoryInfo)
            appendLine("Memory: Ultron uses ${android.os.Debug.getPss() / 1024} MB, ${memory.availMem / 1_048_576} MB free in the phone${if (memory.lowMemory) ", which is low" else ""}")
            Speed.report().forEach(::appendLine)
            app.ultron.assistant.core.Accuracy.report().forEach(::appendLine)
            appendLine("Recent errors:")
            append(ErrorLog.read().joinToString("\n").ifEmpty { "none" })
        }
    }
}
