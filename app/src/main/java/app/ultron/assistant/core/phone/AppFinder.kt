package app.ultron.assistant.core.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import app.ultron.assistant.core.names.NameMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(val name: String, val packageName: String, val names: List<String>, val intent: Intent)

/** Opens a page of Android's settings. The phone's maker may have left it out, and then the closest one opens. */
fun Context.openSettings(intent: Intent) {
    if (!launch(intent) && !launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))) launch(Intent(Settings.ACTION_SETTINGS))
}

/** Starts screens of other apps, and says whether it worked. */
fun Context.launch(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@Singleton
class AppFinder @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val known: List<Pair<String, List<String>>> by lazy {
        checkNotNull(javaClass.classLoader?.getResource("apps.txt")).readText().lineSequence()
            .filter { '=' in it && !it.startsWith("#") }
            .map { line -> line.substringBefore(" = ").trim() to line.substringAfter(" = ").split(',').map { it.trim() } }
            .toList()
    }

    suspend fun installed(): List<AppEntry> = withContext(Dispatchers.IO) {
        val packages = context.packageManager
        val nicknames = known.toMap()
        packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { found ->
                val id = found.activityInfo.packageName
                val label = found.loadLabel(packages).toString()
                val intent = packages.getLaunchIntentForPackage(id) ?: return@mapNotNull null
                AppEntry(label, id, listOf(label) + nicknames[id].orEmpty(), intent)
            }
    }

    /** General words such as "camera" find whichever app this phone uses for them. */
    private fun general(wanted: String): AppEntry? = known.firstNotNullOfOrNull { (id, names) ->
        val name = names.drop(1).find { NameMatcher.similarity(it, wanted) == 1.0 }
        when {
            name == null -> null
            names[0] == "category" -> AppEntry(name, "", names, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, id))
            names[0] == "action" -> AppEntry(name, "", names, Intent(id))
            else -> null
        }
    }?.takeIf { context.packageManager.resolveActivity(it.intent, 0) != null }

    suspend fun find(wanted: String): List<AppEntry> {
        general(wanted)?.let { return listOf(it) }
        return NameMatcher.find(wanted, installed()) { it.names }
    }
}
