package app.ultron.assistant.core.phone

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.content.pm.PackageManager
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What Ultron can ask of an app. There is on purpose nothing that deletes, changes or reads. */
enum class LinkVerb { OPEN, PLAY, SEARCH, START }

/** An installed app, the verbs it declares, and its kind: "music" or "runner". */
data class OwnApp(val app: AppEntry, val verbs: Set<LinkVerb>, val kind: String)

/**
 * The link format for the user's own apps, explained in docs/MY_APPS.md:
 * ultron-app://play?v=1&q=words. An app supports a verb when its manifest has a filter for it, so Android itself
 * answers what is supported, and nothing in the app has to run for that.
 */
class OwnApps @Inject constructor(@param:ApplicationContext private val context: Context, private val finder: AppFinder) {
    suspend fun all(): List<OwnApp> = withContext(Dispatchers.IO) {
        val packages = context.packageManager
        val verbs = HashMap<String, MutableSet<LinkVerb>>()
        val extra = HashMap<String, Pair<String, List<String>>>()
        for (verb in LinkVerb.entries) packages.queryIntentActivities(Intent(Intent.ACTION_VIEW, address(verb, null)), PackageManager.GET_META_DATA).forEach { found ->
            val info = found.activityInfo.takeIf { it.exported && it.packageName != context.packageName } ?: return@forEach
            verbs.getOrPut(info.packageName) { mutableSetOf() } += verb
            info.metaData?.let { data -> extra[info.packageName] = data.getString(KIND).orEmpty().trim().lowercase() to data.getString(NAMES).orEmpty().split(',').map { it.trim().take(40) }.filter { it.isNotEmpty() }.take(6) }
        }
        finder.installed().filter { it.packageName in verbs }.map { app ->
            val (kind, names) = extra[app.packageName] ?: ("" to emptyList())
            OwnApp(app.copy(names = app.names + names), if (isPrivate(app)) setOf(LinkVerb.OPEN) else verbs.getValue(app.packageName), kind)
        }
    }

    /** Whether any app plays sound now. */
    fun playing() = context.getSystemService(AudioManager::class.java).isMusicActive

    fun send(app: OwnApp, verb: LinkVerb, query: String?): Boolean {
        val asked = if (verb in app.verbs) verb else LinkVerb.OPEN
        // An app without the link, or a private one, is only opened like from the home screen.
        return if (asked == LinkVerb.OPEN) context.launch(app.app.intent)
        else context.launch(Intent(Intent.ACTION_VIEW, address(asked, query)).setPackage(app.app.packageName))
    }

    internal companion object {
        const val KIND = "app.ultron.kind"
        const val NAMES = "app.ultron.names"
        const val MOST_LETTERS = 200
        fun address(verb: LinkVerb, query: String?): Uri = Uri.Builder().scheme("ultron-app").authority(verb.name.lowercase()).appendQueryParameter("v", "1")
            .apply { query?.trim()?.take(MOST_LETTERS)?.takeIf { it.isNotEmpty() }?.let { appendQueryParameter("q", it) } }.build()
        /** The Vault holds private things. Ultron may open it and nothing more, whatever it declares. */
        fun isPrivate(app: AppEntry) = app.names.any { Regex("""\bvault\b""", RegexOption.IGNORE_CASE).containsMatchIn(it) } || app.packageName.contains("vault", ignoreCase = true)
    }
}
