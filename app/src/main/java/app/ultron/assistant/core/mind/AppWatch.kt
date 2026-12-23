package app.ultron.assistant.core.mind

import android.content.Context
import android.content.Intent
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay

/** Notices which app was opened, for the habits. Private, banking and login screens are never noticed. */
@Singleton
class AppWatch @Inject constructor(@param:ApplicationContext private val context: Context, private val screen: Screen, private val settings: SettingsStore, private val habits: Habits, private val texts: SpokenTexts, private val device: DeviceState) {
    private var last = ""

    /** [changes] comes with every new window. Nothing is read while the switch is off. */
    suspend fun watch(changes: Flow<Unit>) = changes.collectLatest {
        delay(SETTLED_MILLIS) // Someone who only passes through an app did not come for it.
        look()
    }

    suspend fun look() {
        val now = settings.current()
        if (!now.habits || device.isLocked()) return
        val view = screen.glance() ?: return
        if (view.app.isEmpty() || view.app == last) return
        val home = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        last = view.app
        if (view.app == home || view.appName.isBlank() || context.packageManager.getLaunchIntentForPackage(view.app) == null || OfferRules.isPrivate(view, context.packageName, now.helperSkipped)) return
        habits.opened(view.appName, texts.screenLanguage)
    }

    private companion object { const val SETTLED_MILLIS = 4_000L }
}
