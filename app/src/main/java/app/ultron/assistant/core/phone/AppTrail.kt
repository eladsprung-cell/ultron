package app.ultron.assistant.core.phone

import android.content.Context
import android.content.Intent
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** The last apps in the order they were used, for "next app". Only names of apps, only in memory. */
class Trail(private val most: Int = 10) {
    private val all = mutableListOf<String>()
    private var at = -1

    fun opened(app: String) {
        if (all.getOrNull(at) == app) return
        // A step back or forward keeps the way. Any other app begins a new one, as in a browser.
        if (all.getOrNull(at - 1) == app) { at--; return }
        if (all.getOrNull(at + 1) == app) { at++; return }
        while (all.size > at + 1) all.removeAt(all.lastIndex)
        all += app
        if (all.size > most) all.removeAt(0)
        at = all.lastIndex
    }
    fun next(): String? = all.getOrNull(at + 1)
    fun clear() { all.clear(); at = -1 }
}

@Singleton
class AppTrail @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore) {
    private val trail = Trail()

    suspend fun watch(changes: Flow<Unit>, front: () -> String?) = changes.collectLatest {
        delay(700)
        if (!settings.current().trailOn) { trail.clear(); return@collectLatest }
        val app = front() ?: return@collectLatest
        // The home screen, the keyboard and Ultron are not where someone wants to go back to.
        if (app != context.packageName && app != home() && start(app) != null) trail.opened(app)
    }

    private fun home() = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
    private fun start(app: String) = context.packageManager.getLaunchIntentForPackage(app)
    fun name(app: String): String = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)

    fun next() = trail.next()
    /** The way the home screen opens an app, so it comes back where it was. */
    fun show(app: String): Boolean = start(app)?.let { context.launch(it) } == true
}
