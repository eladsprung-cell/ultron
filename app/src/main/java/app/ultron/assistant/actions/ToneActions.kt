package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.AppTrail
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.Tone
import app.ultron.assistant.core.phone.ToneKind
import app.ultron.assistant.core.phone.Tones
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject

/** Ringtones, and going from app to app. */
class ToneActions @Inject constructor(
    private val tones: Tones, private val players: Players, private val contacts: Contacts, private val device: DeviceState, private val settings: SettingsStore,
    private val trail: AppTrail, private val apps: AppFinder,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action(
            "ringtone_set", "החלפת צלצול", "Changes the ringtone, the notification sound or the alarm sound of the phone, or the ringtone of one contact, to a sound or song that is on the phone",
            text("kind", "סוג: ringtone, notification, alarm", "One of: ringtone, notification, alarm", required = false),
            text("song", "שם השיר או הצליל. this הוא השיר שמתנגן", "The name of the song or sound. this means the song that plays now", required = false),
            text("contact", "איש קשר", "Only for this person", required = false), unlock = true, confirm = true, prepare = ::prepare,
        ) { chosen ->
            val title = chosen.text("title"); val uri = chosen.text("uri"); val person = chosen.textOrNull("contact")
            val kind = ToneKind.valueOf(chosen.text("kind"))
            val changed = if (person != null) tones.setFor(person, uri) else tones.set(kind, uri)
            when {
                !changed -> failed("הטלפון לא קיבל את הצליל הזה. הצליל הקודם נשאר.", "The phone did not accept this sound. The old one stays.")
                person != null -> done("מעכשיו \"$title\" מצלצל כשמתקשרים מ-$person.", "From now on \"$title\" rings when $person calls.")
                else -> done("${names(kind).hebrew} עכשיו: $title.", "The ${names(kind).english} is now $title.")
            }
        },
        action("app_back", "חזרה לאפליקציה", "Goes back to an app that was open", text("app", "אפליקציה", "The app"), unlock = true) { chosen ->
            // "Back to the trip we planned" is about a talk, so other meanings are tried when there is no such app.
            val app = apps.find(chosen.text("app")).firstOrNull() ?: return@action ActionResult.NotUnderstood(LocalizedText("לא מצאתי אפליקציה כזאת.", "I found no such app."))
            if (trail.show(app.packageName)) done("חוזר ל${app.name}.", "Back to ${app.name}.") else failed("לא הצלחתי לפתוח אותה.", "I could not open it.")
        },
        step("app_next", "האפליקציה הבאה", "Goes forward again after going back to a previous app") { trail.next() },
    )

    private fun step(id: String, hebrew: String, english: String, find: () -> String?) = action(id, hebrew, english, permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
        if (!settings.current().trailOn) return@action failed("מעבר בין אפליקציות כבוי. מפעילים אותו בהגדרות > תוספות חכמות. \"תראה לי את האפליקציות האחרונות\" עובד גם בלעדיו.", "Switching between apps is off. Turn it on in Settings > Smart extras. \"Show my recent apps\" works without it.")
        val app = find() ?: return@action failed("אין לי לאן לעבור. אני זוכר רק אפליקציות שנפתחו מאז שהפעלת את זה.", "I have nowhere to go. I only remember apps that were opened since this was turned on.")
        if (trail.show(app)) done("${trail.name(app)}.", "${trail.name(app)}.") else failed("לא הצלחתי לפתוח את ${trail.name(app)}.", "I could not open ${trail.name(app)}.")
    }

    private fun names(kind: ToneKind) = when (kind) {
        ToneKind.RINGTONE -> LocalizedText("הצלצול", "ringtone"); ToneKind.NOTIFICATION -> LocalizedText("צליל ההתראות", "notification sound"); ToneKind.ALARM -> LocalizedText("צליל ההתעוררות של הטלפון", "phone's alarm sound")
    }

    private suspend fun prepare(arguments: Arguments): Preparation {
        if (!settings.current().tonesOn) return rejected("החלפת צלצולים כבויה. מפעילים אותה בהגדרות > תוספות חכמות.", "Changing ringtones is off. Turn it on in Settings > Smart extras.")
        val kind = ToneKind.entries.find { it.name.equals(arguments.textOrNull("kind"), true) } ?: ToneKind.RINGTONE
        val asked = arguments.textOrNull("contact")?.replace(OWNER, "")
        if (asked != null && !tones.mayWriteContacts()) return rejected("בשביל צלצול לאיש קשר צריך הרשאה לשמור אנשי קשר: הגדרות > הרשאות.", "A ringtone for a contact needs the permission to save contacts: Settings > Permissions.")
        if (asked == null && !tones.mayWrite()) return rejected("כדי להחליף צליל צריך הרשאה לשנות הגדרות: הגדרות > הרשאות.", "To change a sound I need the permission to change settings: Settings > Permissions.")
        val people = if (asked == null) listOf(null) else contacts.find(asked).ifEmpty { contacts.find(asked.removeSuffix("s")) }.map { it.name }.distinct().take(4).ifEmpty { return rejected("לא מצאתי את $asked באנשי הקשר.", "I could not find $asked in your contacts.") }
        val said = arguments.textOrNull("song")
        val own = tones.own(kind)
        val songs = tones.songs()
        val found: List<Tone> = if (said == null) own.take(6) else if (said.lowercase() in THIS) {
            val now = players.now()?.takeIf { it.title.isNotBlank() } ?: return rejected("שום שיר לא מתנגן עכשיו, או שחסרה גישה להתראות.", "No song is playing now, or access to notifications is missing.")
            if (!tones.mayReadSongs()) return noSongs()
            songs.filter { same(it.title, now.title) && (now.artist.isBlank() || it.artist.isBlank() || same(it.artist, now.artist)) }.take(4)
                .ifEmpty { return rejected("\"${now.title}\" הוא לא קובץ בטלפון, אלא מגיע מאפליקציה. אי אפשר לעשות ממנו צלצול, ואני לא מוריד שירים.", "\"${now.title}\" is not a file on this phone. It comes from an app, so it cannot be a ringtone, and I do not download songs.") }
        } else {
            NameMatcher.find(said, own + songs) { listOf(it.title, "${it.title} ${it.artist}").distinct() }.take(6)
                .ifEmpty { return if (tones.mayReadSongs()) rejected("לא מצאתי את \"$said\" בטלפון. רק צלילים של הטלפון ושירים ששמורים בו.", "I could not find \"$said\" on this phone. Only the phone's sounds and songs saved on it.") else noSongs() }
        }
        if (found.isEmpty()) return rejected("לא מצאתי צלילים בטלפון.", "I found no sounds on this phone.")
        val options = people.flatMap { person -> found.map { tone -> option(kind, tone, person) } }
        return if (options.size == 1) Preparation.Ready(options[0].arguments, options[0].question!!)
        else Preparation.Choose(LocalizedText("איזה צליל? בחירה מחליפה את ${names(kind).hebrew}${asked?.let { " של $it" }.orEmpty()}.", "Which sound? Choosing one changes the ${names(kind).english}${asked?.let { " for $it" }.orEmpty()}."), options.take(6))
    }

    /** "Dani's ringtone" is for Dani. */
    private val OWNER = Regex("['’]s?$")

    private fun option(kind: ToneKind, tone: Tone, person: String?): Choice {
        val title = listOf(tone.title, tone.artist).filter(String::isNotBlank).joinToString(" - ")
        val values = buildMap<String, Any> { put("kind", kind.name); put("title", title); put("uri", tone.uri); person?.let { put("contact", it) } }
        return Choice(
            listOfNotNull(title, person).joinToString(" · "), values,
            if (person == null) LocalizedText("להחליף את ${names(kind).hebrew} ל\"$title\"?", "Change the ${names(kind).english} to \"$title\"?") else LocalizedText("לקבוע ש\"$title\" יצלצל כשמתקשרים מ-$person?", "Let \"$title\" ring when $person calls?"),
        )
    }

    private fun noSongs() = rejected("כדי למצוא שירים בטלפון צריך הרשאה למוזיקה: הגדרות > הרשאות.", "To find songs on the phone I need the music permission: Settings > Permissions.")
    private fun plain(text: String) = text.lowercase().replace(Regex("\\(.*?\\)|[^\\p{L}\\p{N}]"), "")
    private fun same(a: String, b: String) = plain(a).isNotEmpty() && plain(a) == plain(b)
    private companion object { val THIS = setOf("this", "this song", "the song", "it", "הזה", "השיר הזה", "זה", "אותו") }
}
