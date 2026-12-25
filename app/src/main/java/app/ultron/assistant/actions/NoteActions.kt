package app.ultron.assistant.actions

import android.content.Context
import android.content.Intent
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.names.Relatives
import app.ultron.assistant.core.notes.Notes
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.control.AppCloser
import app.ultron.assistant.core.control.Closed
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalTime
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

/** The voice notebook. */
class NoteActions @Inject constructor(@param:ApplicationContext private val context: Context, private val notes: Notes, private val settings: SettingsStore) : ActionGroup {
    private val Off = off("פנקס קולי", "Voice notebook")
    private suspend fun on() = settings.current().notebook
    private suspend fun missing(topic: String) = notes.topics().let { all ->
        if (all.isEmpty()) ActionResult.Failed(LocalizedText("אין עדיין נושאים בפנקס.", "The notebook has no topics yet.")) else ActionResult.Failed(LocalizedText("אין נושא בשם \"$topic\". יש: ${all.take(8).joinToString(", ")}.", "There is no topic \"$topic\". There is: ${all.take(8).joinToString(", ")}."))
    }

    override val actions: List<UltronAction> = listOf(
        action("note_add", "רישום רעיון", "Writes an idea or a note of the user into the notebook", text("text", "הרעיון", "The note, in the user's words"), text("topic", "נושא", "The topic, only if the user said one", required = false)) {
            if (!on()) return@action Off
            val note = notes.add(it.text("text"), it.textOrNull("topic"))
            if (note.topic.isEmpty()) done("רשמתי.", "Noted.") else done("רשמתי תחת \"${note.topic}\".", "Noted under \"${note.topic}\".")
        },
        action("note_read", "קריאת רעיונות", "Reads the user's notes, newest first", text("topic", "נושא", "The topic. Leave out for all", required = false)) { arguments ->
            if (!on()) return@action Off
            val said = arguments.textOrNull("topic")
            val topic = said?.let { notes.find(it) ?: return@action missing(it) }
            val all = notes.allNow().filter { topic == null || it.topic == topic }
            if (all.isEmpty()) return@action done("הפנקס ריק.", "The notebook is empty.")
            val lines = all.take(MOST).joinToString("\n") { "· ${it.text}" }
            val more = all.size - MOST
            ActionResult.Done(LocalizedText(lines + if (more > 0) "\nועוד $more בפנקס." else "", lines + if (more > 0) "\nAnd $more more in the notebook." else ""), isPrivate = true)
        },
        action("note_topic_rename", "שינוי שם של נושא", "Renames a topic of the notebook. The name of another topic merges the two", text("topic", "נושא", "The topic"), text("to", "שם חדש", "The new name, or the topic to merge into")) {
            if (!on()) return@action Off
            val from = notes.find(it.text("topic")) ?: return@action missing(it.text("topic"))
            val to = notes.find(it.text("to")) ?: it.text("to").trim()
            notes.rename(from, to)
            done("\"$from\" נקרא עכשיו \"$to\".", "\"$from\" is \"$to\" now.")
        },
        action(
            "note_share", "שליחת רעיונות", "Prepares the notes of one topic for sending. The user picks the app and the person", text("topic", "נושא", "The topic"), unlock = true, confirm = true,
            prepare = prepare@{
                if (!on()) return@prepare Preparation.Rejected(Off.reason)
                val topic = notes.find(it.text("topic")) ?: return@prepare Preparation.Rejected(missing(it.text("topic")).reason)
                val count = notes.allNow().count { note -> note.topic == topic }
                Preparation.Ready(mapOf("topic" to topic), LocalizedText("לשתף $count רעיונות מ\"$topic\"? אחר כך בוחרים לאן.", "Share $count ideas from \"$topic\"? Then you choose where to."))
            },
        ) {
            val words = notes.allNow().filter { note -> note.topic == it.text("topic") }.joinToString("\n") { note -> "· ${note.text}" }
            if (context.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null))) done("בוחרים לאן לשלוח.", "Choose where to send it.") else failed("לא הצלחתי לפתוח את השיתוף.", "I could not open the sharing.")
        },
        action("diary_read", "היומן של אולטרון", "Reads Ultron's last diary page aloud") {
            if (!settings.current().diary) return@action off("היומן של אולטרון", "Ultron's diary")
            val page = notes.pages().firstOrNull() ?: return@action done("עוד לא כתבתי. אני כותב בערב.", "I have not written yet. I write in the evening.")
            ActionResult.Done(LocalizedText(page.text, page.text), isPrivate = true)
        },
    )
    private companion object { const val MOST = 10 }
}

/** Who is who, and closing apps. */
class WhoActions @Inject constructor(private val relatives: Relatives, private val contacts: Contacts, private val device: DeviceState, private val settings: SettingsStore) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action(
            "who_is", "מי זה מי", "Remembers which contact is the user's brother, boss and so on. Only when the user says it", text("relation", "קרבה", "Such as brother, mother or boss"), text("contact", "איש קשר", "The contact's name"), lockChoice = true,
            prepare = prepare@{ said ->
                // Without the switch, or without such a contact, the sentence probably means something else, such as "my brother is ill".
                val nothing = Preparation.NotUnderstood(LocalizedText("לא מצאתי את ${said.text("contact")} באנשי הקשר.", "I could not find ${said.text("contact")} in your contacts."))
                if (!settings.current().whosWho || !device.isGranted(AppPermission.CONTACTS)) return@prepare nothing
                val relation = Relation.of(said.text("relation")) ?: return@prepare nothing
                if (said.text("contact").lowercase() in setOf("who", "whos", "who's", "מי")) return@prepare Preparation.Rejected(
                    relatives.name(relation.english)?.let { name -> LocalizedText("${relation.hebrew}: $name.", "Your ${relation.english}: $name.") } ?: Relation.unknown(relation.english)!!,
                )
                val names = contacts.find(said.text("contact")).map { it.name }.distinct()
                fun values(name: String): Map<String, Any> = mapOf("relation" to relation.english, "contact" to name)
                when (names.size) {
                    0 -> nothing
                    1 -> Preparation.Ready(values(names[0]))
                    else -> Preparation.Choose(LocalizedText("למי הכוונה?", "Which one do you mean?"), names.take(6).map { Choice(it, values(it)) })
                }
            },
        ) {
            val relation = Relation.of(it.text("relation")) ?: return@action failed("אני לא מכיר את הקרבה הזאת.", "I do not know that relation.")
            relatives.save(relation, it.text("contact"))
            done("אזכור: ${relation.hebrew} = ${it.text("contact")}.", "I will remember: ${relation.english} = ${it.text("contact")}.")
        },
        action("who_forget", "לשכוח מי זה מי", "Forgets which contact is the user's brother, boss and so on", text("relation", "קרבה", "Such as brother, mother or boss")) {
            val relation = Relation.of(it.text("relation")) ?: return@action failed("אני לא מכיר את הקרבה הזאת.", "I do not know that relation.")
            relatives.forget(relation); done("שכחתי.", "Forgotten.")
        },
    )
}

/** Closing apps through the list of recent apps. */
class CloseActions @Inject constructor(private val closer: AppCloser, private val finder: AppFinder, private val box: AlertBox, private val settings: SettingsStore, @param:ApplicationContext private val context: Context) : ActionGroup {
    private val needed = setOf(AppPermission.ACCESSIBILITY)
    private val Off = off("סגירת אפליקציות בקול", "Close apps by voice")
    private val InCall = LocalizedText("יש שיחה עכשיו, אז אני לא סוגר כלום.", "There is a call now, so I close nothing.")
    private suspend fun stop(): LocalizedText? = if (!settings.current().closeApps) Off.reason else if (box.inCall()) InCall else null

    override val actions: List<UltronAction> = listOf(
        action(
            "apps_close_all", "סגירת כל האפליקציות", "Closes all recent apps", permissions = needed, unlock = true, confirm = true,
            prepare = prepare@{ stop()?.let { return@prepare Preparation.Rejected(it) }; Preparation.Ready(emptyMap(), LocalizedText("לסגור את כל האפליקציות? הורדה או תשלום שבאמצע ייעצרו.", "Close all apps? A download or a payment in progress would stop.")) },
        ) {
            when (closer.all()) {
                Closed.DONE -> done("סגרתי הכול.", "All closed.")
                Closed.NOT_FOUND -> failed("לא מצאתי את הכפתור \"סגור הכל\" ברשימת האפליקציות.", "I did not find the \"Close all\" button in the list of apps.")
                Closed.REFUSED -> failed("הטלפון לא נתן לסגור.", "The phone did not allow it.")
            }
        },
        action(
            "app_close", "סגירת אפליקציה", "Closes one recent app", text("app", "אפליקציה", "The app's name"), permissions = needed, unlock = true, confirm = true,
            prepare = prepare@{ said ->
                // "Close the blinds" is no app.
                val app = finder.find(said.text("app")).firstOrNull() ?: return@prepare Preparation.NotUnderstood(LocalizedText("לא מצאתי אפליקציה כזאת.", "I found no such app."))
                stop()?.let { return@prepare Preparation.Rejected(it) }
                if (app.packageName == context.packageName) return@prepare Preparation.Rejected(LocalizedText("את עצמי אני לא סוגר. אפשר לומר \"תפסיק להקשיב\".", "I do not close myself. You can say \"stop listening\"."))
                val busy = box.busy(app.packageName)
                Preparation.Ready(mapOf("app" to app.packageName, "name" to app.name), LocalizedText("${app.name} באמצע משהו, כמו הורדה. לסגור בכל זאת?", "${app.name} is in the middle of something, such as a download. Close it anyway?"), harmless = !busy)
            },
        ) {
            val app = finder.find(it.textOrNull("name") ?: it.text("app")).firstOrNull { one -> one.packageName == it.text("app") } ?: return@action failed("לא מצאתי אפליקציה כזאת.", "I found no such app.")
            when (closer.one((app.names + app.name).distinct())) {
                Closed.DONE -> done("סגרתי את ${app.name}.", "Closed ${app.name}.")
                Closed.NOT_FOUND -> failed("${app.name} לא ברשימת האפליקציות הפתוחות, או שהטלפון לא מראה לי אותה.", "${app.name} is not among the open apps, or the phone does not show it to me.")
                Closed.REFUSED -> failed("הטלפון לא נתן לי לסגור את ${app.name}. אפשר להחליק אותה מהרשימה.", "The phone did not let me close ${app.name}. You can swipe it away in the list.")
            }
        },
    )
}

/** Answers to a reminder that came back. */
class FollowUpActions @Inject constructor(private val scheduler: Scheduler) : ActionGroup {
    private suspend fun last() = scheduler.allNow().filter { it.kind == Kind.REMINDER && it.followed > 0 }.minByOrNull { it.at }
    private val None = Preparation.NotUnderstood(LocalizedText("אין תזכורת שמחכה לתשובה.", "No reminder is waiting for an answer."))
    private val ready: suspend (Arguments) -> Preparation = { if (last() == null) None else Preparation.Ready(emptyMap()) }

    override val actions: List<UltronAction> = listOf(
        action("reminder_done", "התזכורת בוצעה", "Marks the last reminder as done, so it does not come back", prepare = ready) {
            val item = last() ?: return@action failed("אין תזכורת שמחכה לתשובה.", "No reminder is waiting for an answer.")
            scheduler.stopFollowing(item.label); done("יפה. לא אזכיר שוב: ${item.label}", "Good. I will not remind you again: ${item.label}")
        },
        action("reminder_evening", "דחיית תזכורת לערב", "Moves the last reminder to the evening", prepare = ready) {
            val item = last() ?: return@action failed("אין תזכורת שמחכה לתשובה.", "No reminder is waiting for an answer.")
            scheduler.stopFollowing(item.label)
            val now = scheduler.localNow()
            val evening = now.toLocalDate().atTime(LocalTime.of(19, 0)).let { if (it > now) it else it.plusDays(1) }
            scheduler.plan(Kind.REMINDER, evening, label = item.label)
            val moment = Say.moment(evening, now.toLocalDate())
            done("אזכיר ${moment.hebrew}: ${item.label}", "I will remind you ${moment.english}: ${item.label}")
        },
    )
}

/** A recording of the screen. Android asks every time, and nothing can answer for the user. */
class ScreenRecordActions @Inject constructor(@param:ApplicationContext private val context: Context, private val recording: app.ultron.assistant.core.screen.ScreenRecording, private val settings: SettingsStore) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        // With the accessibility service Ultron sees a login or a payment, and stops there.
        action("screen_record", "הקלטת מסך", "Records the screen without sound. Android asks the user every time", app.ultron.assistant.core.action.number("seconds", "שניות", "How many seconds. Leave out if the user did not say", required = false), permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
            if (!settings.current().screenRecord) return@action off("הקלטת מסך", "Screen recording")
            if (recording.running.value) return@action failed("כבר יש הקלטה.", "A recording is already running.")
            val seconds = (it.numberOrNull("seconds") ?: 0.0).toInt().coerceIn(0, app.ultron.assistant.core.screen.ScreenRecordService.LONGEST)
            if (!context.launch(app.ultron.assistant.core.screen.ScreenRecordActivity.intent(context, seconds))) return@action failed("הטלפון לא נתן לפתוח את השאלה.", "The phone did not let me open the question.")
            done("אנדרואיד שואל בכל פעם. מאשרים, וההקלטה מתחילה. בלי צליל, והיא נעצרת במסך עם סיסמה או תשלום.", "Android asks every time. Say yes there, and it starts. Without sound, and it stops at a screen with a password or a payment.")
        },
        action("screen_record_stop", "סיום הקלטת מסך", "Stops the screen recording and saves it") {
            if (!recording.running.value) return@action failed("המסך לא מוקלט עכשיו.", "The screen is not being recorded.")
            app.ultron.assistant.core.screen.ScreenRecordService.stop(context); done("נשמר בתיקייה Movies.", "Saved in the Movies folder.")
        },
    )
}
