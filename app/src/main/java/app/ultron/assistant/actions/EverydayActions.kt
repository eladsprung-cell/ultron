package app.ultron.assistant.actions

import android.content.Context
import android.content.Intent
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.dictation.Snippets
import app.ultron.assistant.core.messages.ForeignMessages
import app.ultron.assistant.core.music.PlayerButtons
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.notes.NoteApp
import app.ultron.assistant.core.notes.OutsideNotes
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.DataPeriod
import app.ultron.assistant.core.phone.DataUse
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.translate.Translated
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private fun off(hebrew: String, english: String) = LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras.")

/** The user's own notes app, episodes, the name of a song, data usage and translated messages. */
class EverydayActions @Inject constructor(
    private val notes: OutsideNotes, private val players: Players, private val buttons: PlayerButtons, private val songs: SongFinder, private val data: DataUse, private val foreign: ForeignMessages,
    private val settings: SettingsStore, private val navigator: Navigator,
) : ActionGroup {
    private val notesOff = off("פתקים באפליקציה שלי", "Notes in my app")

    private suspend fun app(arguments: Arguments, retry: (NoteApp) -> Map<String, Any>): Any {
        val all = notes.installed()
        if (all.isEmpty()) return rejected("לא מצאתי את Samsung Notes או Google Keep.", "I found neither Samsung Notes nor Google Keep.")
        NoteApp.named(arguments.textOrNull("app"))?.let { return if (it in all) it else rejected("${it.hebrew} לא מותקן.", "${it.english} is not installed.") }
        NoteApp.named(settings.current().noteApp)?.takeIf { it in all }?.let { return it }
        return if (all.size == 1) all[0] else Preparation.Choose(LocalizedText("באיזו אפליקציה?", "In which app?"), all.map { Choice(it.english, retry(it)) })
    }

    private fun episode(id: String, hebrew: String, english: String, next: Boolean) = action(id, hebrew, english, permissions = setOf(AppPermission.NOTIFICATION_ACCESS)) {
        if (!settings.current().podcastsOn) return@action ActionResult.Failed(off("פודקאסטים בקול", "Podcasts by voice"))
        if (players.now() == null) failed("לא מתנגן כלום.", "Nothing is playing.")
        else if (buttons.episode(next)) if (next) done("הפרק הבא.", "Next episode.") else done("הפרק הקודם.", "Previous episode.")
        else failed("האפליקציה לא נותנת לעבור פרק, ולא מצאתי בה את הכפתור.", "The app does not let me change the episode, and I did not find its button.")
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "outside_note_add", "פתק באפליקציית הפתקים", "Writes a note into the user's own notes app, Samsung Notes or Google Keep. Only when the user says my notes, Keep or Samsung Notes",
            text("text", "מה לכתוב", "The words of the note"), text("title", "כותרת", "The name of a new note", required = false), text("note", "לאיזה פתק", "The name of an existing note, to add to it", required = false),
            text("app", "באיזו אפליקציה", "keep or samsung. The usual one when left out", required = false), unlock = true, confirm = true,
            prepare = prepare@{ given ->
                if (!settings.current().outsideNotes) return@prepare Preparation.Rejected(notesOff)
                val text = given.text("text")
                if (Snippets.isSecret("", text)) return@prepare rejected("זה נראה כמו סיסמה או קוד, ואני לא כותב כאלה.", "That looks like a password or a code, and I do not write those.")
                when (val app = app(given) { given.values + ("app" to it.name) }) {
                    is NoteApp -> {
                        val at = given.textOrNull("note"); val title = given.textOrNull("title")
                        Preparation.Ready(
                            given.values + ("app" to app.name),
                            when {
                                at != null -> LocalizedText("להוסיף לפתק \"$at\" ב-${app.hebrew}: \"$text\"?", "Add to the note \"$at\" in ${app.english}: \"$text\"?")
                                title != null -> LocalizedText("פתק חדש בשם \"$title\" ב-${app.hebrew}: \"$text\"?", "A new note called \"$title\" in ${app.english}: \"$text\"?")
                                else -> LocalizedText("פתק חדש ב-${app.hebrew}: \"$text\"?", "A new note in ${app.english}: \"$text\"?")
                            },
                        )
                    }
                    else -> app as Preparation
                }
            },
        ) { chosen ->
            val app = NoteApp.valueOf(chosen.text("app")); val at = chosen.textOrNull("note")
            settings.update { it.copy(noteApp = app.name) }
            when (if (at != null) notes.append(app, at, chosen.text("text")) else notes.create(app, chosen.textOrNull("title"), chosen.text("text"))) {
                OutsideNotes.Result.SAVED -> done("נכתב ב-${app.hebrew}.", "Written in ${app.english}.")
                OutsideNotes.Result.OPEN -> done("הפתק פתוח ב-${app.hebrew}. שם שומרים אותו.", "The note is open in ${app.english}. Save it there.")
                OutsideNotes.Result.NOT_FOUND -> failed("לא מצאתי פתק בשם \"$at\". לא נכתב כלום.", "I found no note called \"$at\". Nothing was written.")
                OutsideNotes.Result.SEVERAL -> failed("יש כמה פתקים בשם \"$at\". לא נכתב כלום.", "There are several notes called \"$at\". Nothing was written.")
                OutsideNotes.Result.REFUSED -> if (at != null) failed("לא הצלחתי להוסיף לפתק. לזה צריך את שירות הנגישות. לא נכתב כלום.", "I could not add to the note. That needs the accessibility service. Nothing was written.")
                else failed("${app.hebrew} לא קיבל את הפתק.", "${app.english} did not take the note.")
            }
        },
        action(
            "outside_note_read", "קריאת פתק אחד", "Reads one note that the user names from Samsung Notes or Google Keep", text("note", "איזה פתק", "The name of the note"), text("app", "באיזו אפליקציה", "keep or samsung", required = false),
            permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true,
            prepare = prepare@{ given ->
                if (!settings.current().outsideNotes) return@prepare Preparation.Rejected(notesOff)
                when (val app = app(given) { given.values + ("app" to it.name) }) { is NoteApp -> Preparation.Ready(given.values + ("app" to app.name)); else -> app as Preparation }
            },
        ) { chosen ->
            val name = chosen.text("note"); val (result, text) = notes.read(NoteApp.valueOf(chosen.text("app")), name)
            when {
                result == OutsideNotes.Result.SEVERAL -> failed("יש כמה פתקים בשם \"$name\".", "There are several notes called \"$name\".")
                result != OutsideNotes.Result.OPEN -> failed("לא מצאתי פתק בשם \"$name\".", "I found no note called \"$name\".")
                text.isBlank() -> failed("הפתק פתוח, אבל האפליקציה לא מגלה מה כתוב בו.", "The note is open, but the app does not tell what it says.")
                else -> ActionResult.Done(LocalizedText(text, text), isPrivate = true)
            }
        },
        episode("episode_next", "הפרק הבא", "Plays the next episode of a podcast", true),
        episode("episode_previous", "הפרק הקודם", "Plays the previous episode of a podcast", false),
        action("song_find", "איזה שיר זה", "Opens Google's own song search, for music that plays nearby or that the user hums", internet = true, unlock = true) {
            if (!settings.current().humOn) return@action ActionResult.Failed(off("זיהוי שיר", "Name a song"))
            songs.open()
        },
        action(
            "data_usage", "כמה גלישה צרכתי", "Tells how much data the phone used, on mobile or Wi-Fi, and which app used the most", text("period", "תקופה", "today, yesterday, week, month or last_month", required = false),
            text("network", "רשת", "mobile or wifi", required = false), flag("top", "איזו אפליקציה", "True when the user asks which app used the most", required = false), permissions = setOf(AppPermission.USAGE),
        ) { asked ->
            if (!settings.current().dataOn) return@action ActionResult.Failed(off("שאלות על הגלישה", "Data usage questions"))
            val period = runCatching { DataPeriod.valueOf(asked.textOrNull("period").orEmpty().uppercase()) }.getOrDefault(DataPeriod.MONTH); val wifi = asked.textOrNull("network") == "wifi"
            val sum = data.sum(period, wifi) ?: return@action failed("אנדרואיד לא גילה את זה עכשיו.", "Android did not tell that now.")
            val time = when (period) { DataPeriod.TODAY -> "היום" to "today"; DataPeriod.YESTERDAY -> "אתמול" to "yesterday"; DataPeriod.WEEK -> "השבוע" to "this week"; DataPeriod.MONTH -> "החודש" to "this month"; DataPeriod.LAST_MONTH -> "בחודש שעבר" to "last month" }
            val network = if (wifi) "ב-Wi-Fi" to "on Wi-Fi" else "בסלולר" to "on mobile data"
            val apps = sum.apps.take(3).joinToString(", ") { "${it.name} ${DataUse.size(it.bytes)}" }
            val hebrew = sum.apps.take(3).joinToString(", ") { "${it.hebrew} ${DataUse.size(it.bytes)}" }
            ActionResult.Done(
                if (asked.values["top"] == true && sum.apps.isNotEmpty()) LocalizedText("הכי הרבה ${time.first} ${network.first}: $hebrew.", "The most ${time.second} ${network.second}: $apps.")
                else LocalizedText("${time.first} ${network.first}: ${DataUse.size(sum.total)}.", "${time.second.replaceFirstChar(Char::uppercase)} ${network.second}: ${DataUse.size(sum.total)}."),
                isPrivate = true,
            )
        },
        action("message_translate", "תרגום ההודעה האחרונה", "Translates the last message that is still in the notifications, on the phone", text("contact", "ממי", "Whose message. The newest when left out", required = false), permissions = setOf(AppPermission.NOTIFICATION_ACCESS), unlock = true) { asked ->
            if (!settings.current().translateIn) return@action ActionResult.Failed(off("תרגום הודעות", "Translate messages"))
            val (person, result) = foreign.last(asked.textOrNull("contact")) ?: return@action failed("אין עכשיו הודעה בהתראות.", "There is no message in the notifications now.")
            when (result) {
                is Translated.Text -> ActionResult.Done(LocalizedText("$person: ${result.text}", "$person: ${result.text}"), isPrivate = true)
                Translated.NoModel -> failed("לתרגום צריך להוריד את קובץ השפה פעם אחת, עם אינטרנט.", "Translation needs the language file, downloaded once with internet.")
                Translated.Failed -> failed("לא זיהיתי את השפה.", "I did not recognize the language.")
            }
        },
        action("sleep_hours_open", "שעות השינה שלמדתי", "Shows the sleep times that Ultron noticed") { navigator.open("sleep_times"); done("הנה.", "Here.") },
    )
}

/** Google's song search. Ultron keeps no sound. */
class SongFinder @Inject constructor(@param:ApplicationContext private val context: Context) {
    fun open(): ActionResult {
        // Google does not document this name, so it is used only when the Google app on this phone answers to it.
        if (context.launch(Intent("$GOOGLE.MUSIC_SEARCH").setPackage(GOOGLE))) return done("Google מקשיב. אפשר לזמזם.", "Google is listening. You can hum.")
        val app = context.packageManager.getLaunchIntentForPackage(GOOGLE)
        return if (app != null && context.launch(app)) done("פתחתי את Google. נוגעים במיקרופון ואז ב\"חיפוש שיר\".", "I opened Google. Touch the microphone and then \"Search a song\".")
        else failed("האפליקציה של Google לא מותקנת או כבויה.", "The Google app is missing or turned off.")
    }
    private companion object { const val GOOGLE = "com.google.android.googlequicksearchbox" }
}
