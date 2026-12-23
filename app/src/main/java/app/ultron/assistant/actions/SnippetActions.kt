package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.dictation.FieldResult
import app.ultron.assistant.core.dictation.Snippets
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.dictation.isMoneyApp
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.names.UsualApps
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.routine.Promises
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.Lazy
import javax.inject.Inject

/** Texts that are kept to be written by voice, a reminder for what was promised, the usual app of a person, and how much of a robot Ultron sounds like. */
class SnippetActions @Inject constructor(
    private val snippets: Snippets, private val fields: TextFields, private val usual: UsualApps, private val contacts: Contacts, private val scheduler: Scheduler, private val settings: SettingsStore,
    private val gate: Gate, private val device: DeviceState, private val registry: Lazy<ActionRegistry>, private val open: app.ultron.assistant.core.Navigator,
) : ActionGroup {
    private fun off(hebrew: String, english: String) = failed("\"$hebrew\" כבוי. מפעילים אותו בהגדרות > תוספות חכמות.", "\"$english\" is off. Turn it on in Settings > Smart extras.")
    private val name = text("name", "שם הקטע", "The name of the snippet, such as email or address")
    private suspend fun on() = settings.current().snippetsOn && !gate.kids

    override val actions: List<UltronAction> = listOf(
        action("snippet_put", "כתיבת קטע שמור", "Writes one of the user's saved snippets into the open text field. It never sends", name, permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
            val asked = it.text("name")
            // "Write good morning here" may be something else.
            val found = (if (on()) snippets.find(asked) else null) ?: return@action ActionResult.NotUnderstood(LocalizedText("אין לי קטע שמור בשם \"$asked\". מוסיפים בהגדרות > תוספות חכמות > קטעים.", "I have no snippet called \"$asked\". Add one in Settings > Smart extras > Snippets."))
            when (val field = fields.read()) {
                FieldResult.None -> failed("אין כאן שדה טקסט פתוח.", "No text field is open here.")
                FieldResult.Secret -> failed("יש כאן שדה סיסמה או קוד, ואני לא נוגע במסכים כאלה.", "This screen has a password or code field, and I never touch those.")
                is FieldResult.Open -> if (isMoneyApp(field.state.app)) failed("אני לא נוגע באפליקציות של בנקים ותשלומים.", "I do not touch banking or payment apps.")
                else if (fields.change(0, (if (field.state.before.lastOrNull()?.isWhitespace() == false) " " else "") + found.text)) done("כתבתי. עוד לא נשלח דבר.", "Written. Nothing is sent yet.")
                else failed("האפליקציה לא נותנת לכתוב כאן.", "This app does not let me write here.")
            }
        },
        action("snippet_save", "שמירת קטע", "Saves a snippet that can be written later by its name", name, text("text", "הטקסט", "The text, word for word"), unlock = true) {
            if (!on()) return@action off("קטעים בקול", "Snippets by voice")
            val asked = it.text("name")
            if (snippets.allNow().size >= Snippets.MOST) return@action failed("יש כבר ${Snippets.MOST} קטעים. אפשר למחוק אחד קודם.", "There are ${Snippets.MOST} snippets already. Delete one first.")
            if (snippets.save(asked, it.text("text"))) ActionResult.Done(LocalizedText("שמרתי. \"תכתוב פה את $asked\" יכתוב את זה.", "Saved. \"Write $asked here\" writes it."), isPrivate = true)
            else failed("זה נראה כמו סיסמה, קוד, כרטיס או מספר זהות, ודברים כאלה אני לא שומר.", "This looks like a password, a code, a card or an identity number, and I do not keep those.")
        },
        action("snippet_list", "הקטעים השמורים", "Opens the list of saved snippets", unlock = true) { if (!on()) off("קטעים בקול", "Snippets by voice") else { open.open("snippets"); done("הנה הקטעים.", "Here are the snippets.") } },
        action(
            "snippet_delete", "מחיקת קטע", "Deletes a saved snippet", name, unlock = true, confirm = true,
            prepare = { said -> snippets.find(said.text("name"))?.takeIf { on() }?.let { Preparation.Ready(mapOf("name" to it.name), LocalizedText("למחוק את הקטע \"${it.name}\"?", "Delete the snippet \"${it.name}\"?")) } ?: Preparation.NotUnderstood(LocalizedText("אין קטע כזה.", "There is no such snippet.")) },
        ) { snippets.remove(it.text("name")); done("מחקתי.", "Deleted.") },
        action("stickers_open", "מדבקות של אולטרון", "Opens the page with Ultron's stickers for WhatsApp") { if (gate.kids || !settings.current().stickersOn) off("מדבקות לוואטסאפ", "Stickers for WhatsApp") else { open.open("stickers"); done("הנה המדבקות. משם מוסיפים אותן לוואטסאפ.", "Here are the stickers. Add them to WhatsApp from there.") } },
        action(
            "promise_remind", "תזכורת למה שהבטחת", "Offers a reminder for something the user said they would do", text("said", "המשפט", "The user's own sentence"), unlock = true, confirm = true,
            prepare = { said ->
                val now = scheduler.localNow()
                val found = if (settings.current().promisesOn && !gate.kids) Promises.read(said.text("said"), now) else null
                if (found == null) Preparation.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand.")) else {
                    val at = Say.moment(found.time, now.toLocalDate())
                    Preparation.Ready(mapOf("said" to found.what, "time" to found.time.toString()), LocalizedText("להזכיר לך ${at.hebrew}: ${found.what}?", "Remind you ${at.english}: ${found.what}?"))
                }
            },
        ) { registry.get().run("reminder_set", mapOf("text" to it.text("said"), "time" to it.text("time")), byUser = true) },
        action("usual_app_set", "האפליקציה הקבועה של אדם", "Sets with which app one person is written to when no app is named", text("contact", "עם מי", "The contact's name"), text("app", "באיזו אפליקציה", "One of: whatsapp, sms, telegram"), unlock = true) {
            if (!settings.current().usualAppOn || gate.kids) return@action off("האפליקציה הקבועה לכל אדם", "Usual app for each person")
            val app = ChatApp.named(it.text("app")) ?: return@action ActionResult.NotUnderstood(LocalizedText("אני שולח בוואטסאפ, SMS או טלגרם.", "I can send with WhatsApp, SMS or Telegram."))
            val said = it.text("contact")
            val found = if (device.isGranted(AppPermission.CONTACTS)) contacts.find(said).map { one -> one.name }.distinct() else listOf(said)
            val person = found.singleOrNull() ?: return@action failed(if (found.isEmpty()) "לא מצאתי את $said באנשי הקשר." else "יש כמה אנשים שמתאימים ל-$said. אפשר לומר שם מלא.", if (found.isEmpty()) "I could not find $said in your contacts." else "More than one person fits $said. Say the full name.")
            usual.choose(person, app)
            done("מעכשיו אכתוב ל-$person ב-${app.hebrew}, אם לא אומרים אחרת.", "From now on I write to $person with ${app.english}, unless you say otherwise.")
        },
        action("robot_amount", "כמה רובוט יש בקול", "Makes Ultron's voice more like a robot or more like a human", flag("more", "יותר רובוט", "true for more robot, false for more human")) {
            val more = it.flag("more")
            settings.update { set -> set.copy(humanRobot = true, robotAmount = ((if (set.humanRobot) set.robotAmount else 0f) + if (more) 0.2f else -0.2f).coerceIn(0f, 1f)) }
            if (more) done("ככה אני נשמע יותר כמו רובוט.", "This is how I sound with more robot.") else done("ככה אני נשמע יותר אנושי.", "This is how I sound more human.")
        },
    )
}
