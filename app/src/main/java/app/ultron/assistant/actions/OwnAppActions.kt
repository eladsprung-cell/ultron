package app.ultron.assistant.actions

import kotlinx.coroutines.delay
import app.ultron.assistant.core.control.Verdict
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.Safety
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.phone.LinkVerb
import app.ultron.assistant.core.phone.OwnApp
import app.ultron.assistant.core.phone.OwnApps
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject

/** The user's own apps, by the small link format of docs/MY_APPS.md. */
class OwnAppActions @Inject constructor(private val own: OwnApps, private val settings: SettingsStore, private val screen: Screen, @param:ApplicationContext private val context: Context) : ActionGroup {
    private val app = text("app", "שם האפליקציה", "The name of the app")
    private val query = text("query", "מה", "The words to play or to search")
    private fun unknown(name: String) = Preparation.NotUnderstood(LocalizedText("האפליקציה \"$name\" לא מותקנת, או שעוד לא תומכת בזה.", "The app \"$name\" is not installed, or does not support this yet."))

    private suspend fun pick(apps: List<OwnApp>, name: String, arguments: Map<String, Any>): Preparation = when (apps.size) {
        0 -> unknown(name)
        1 -> Preparation.Ready(arguments + mapOf("app" to apps[0].app.name, "package" to apps[0].app.packageName))
        else -> Preparation.Choose(LocalizedText("באיזו אפליקציה?", "Which app?"), apps.take(6).map { one -> Choice(LocalizedText(one.app.name, one.app.name), arguments + mapOf("app" to one.app.name, "package" to one.app.packageName)) })
    }

    private suspend fun named(arguments: Arguments, verb: LinkVerb): Preparation {
        val all = if (settings.current().ownApps) own.all() else emptyList()
        fun find(name: String) = NameMatcher.find(name, all) { it.app.names }
        val said = arguments.text("query"); val name = arguments.text("app")
        // "Play Bohemian Rhapsody in X" is clear. In Hebrew, the ב of the app may be another ב in the sentence.
        val whole = "$said ב$name"
        val splits = listOf(said to name) + Regex(""" ב(?=[\p{L}\p{N}])""").findAll(whole).map { whole.substring(0, it.range.first) to whole.substring(it.range.last + 1) }
        // The split whose end sounds most like the name of an app.
        val best = splits.filter { it.first.isNotBlank() }.map { split -> split to (find(split.second).filter { verb in it.verbs }.flatMap { it.app.names }.maxOfOrNull { NameMatcher.similarity(split.second, it) } ?: 0.0) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
        if (best != null) return pick(find(best.second).filter { verb in it.verbs }, best.second, mapOf("query" to best.first.trim()))
        return unknown(name)
    }

    private suspend fun send(arguments: Arguments, verb: LinkVerb) = own.all().find { it.app.packageName == arguments.text("package") }?.takeIf { own.send(it, verb, arguments.textOrNull("query")) }

    internal var stepMillis = 500L
    internal var sound: () -> Boolean = own::playing
    private suspend fun soundWithin(steps: Int): Boolean { repeat(steps) { delay(stepMillis); if (sound()) return true }; return false }

    /** True only when sound really started. Only a name that fits the words is tapped, and never anything risky. */
    private suspend fun plays(app: OwnApp, query: String): Boolean {
        if (soundWithin(6)) return true
        val view = screen.read()?.takeIf { it.app == app.app.packageName } ?: return false
        val song = view.items.filter { !it.field && it.label.isNotBlank() && it.label.length < 120 && Safety.tap(view, it, context.packageName) == Verdict.Fine }
            .map { it to (if (it.label.contains(query, ignoreCase = true)) 1.0 - it.label.length / 1_000.0 else NameMatcher.similarity(query, it.label)) }
            .filter { it.second >= SOUNDS_LIKE }.maxByOrNull { it.second }?.first ?: return false
        return screen.tap(song) && soundWithin(10)
    }

    override val actions: List<UltronAction> = listOf(
        action("own_app_play", "ניגון באפליקציה שלי", "Asks one of the user's own apps to play a song", query, app, unlock = true, prepare = { named(it, LinkVerb.PLAY) }) {
            val quiet = !sound()
            val app = send(it, LinkVerb.PLAY)
            // An app may only show the song. Then Ultron taps it, like the user would.
            if (app != null && quiet && LinkVerb.PLAY in app.verbs && plays(app, it.text("query"))) done("\"${it.text("query")}\" מתנגן ב${it.text("app")}.", "\"${it.text("query")}\" is playing in ${it.text("app")}.")
            // The other app does not report back, so Ultron says what he asked for and not that it plays.
            else if (app != null) done("ביקשתי מ${it.text("app")} לנגן \"${it.text("query")}\".", "I asked ${it.text("app")} to play \"${it.text("query")}\".") else NotOpened
        },
        action("own_app_search", "חיפוש באפליקציה שלי", "Asks one of the user's own apps to search", query, app, unlock = true, prepare = { named(it, LinkVerb.SEARCH) }) {
            if (send(it, LinkVerb.SEARCH) != null) done("ביקשתי מ${it.text("app")} לחפש \"${it.text("query")}\".", "I asked ${it.text("app")} to search for \"${it.text("query")}\".") else NotOpened
        },
        action(
            "own_app_start", "התחלת משחק באפליקציה שלי", "Opens one of the user's own games and starts it", text("app", "שם המשחק, או runner", "The name of the game, or runner for the running game", required = false), unlock = true,
            prepare = prepare@{ arguments ->
                val name = arguments.textOrNull("app") ?: "runner"
                val all = if (settings.current().ownApps) own.all() else emptyList()
                val found = if (name == "runner") all.filter { it.kind == "runner" } else NameMatcher.find(name, all) { it.app.names }.filter { LinkVerb.START in it.verbs }
                if (found.isEmpty() && name == "runner") Preparation.NotUnderstood(LocalizedText("לא מצאתי משחק ריצה שלך שתומך בזה. ההוראות ב-docs/MY_APPS.md.", "I found no runner game of yours that supports this. The instructions are in docs/MY_APPS.md.")) else pick(found, name, emptyMap())
            },
        ) {
            val game = send(it, LinkVerb.START) ?: return@action NotOpened
            if (LinkVerb.START in game.verbs) done("ביקשתי מ${it.text("app")} להתחיל.", "I asked ${it.text("app")} to start.") else done("${it.text("app")} נפתח. את המשחק מתחילים שם.", "${it.text("app")} is open. Start the game there.")
        },
    )

    private companion object { const val SOUNDS_LIKE = 0.8 }
}
