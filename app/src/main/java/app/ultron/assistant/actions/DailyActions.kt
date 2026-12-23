package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.brain.KeptAnswers
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.drive.DrivingState
import app.ultron.assistant.core.files.Downloads
import app.ultron.assistant.core.kids.Stories
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.MessageLater
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.SaidMessage
import app.ultron.assistant.core.messages.SendResult
import app.ultron.assistant.core.messages.findRecipients
import app.ultron.assistant.core.names.UsualApps
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.persona.CallName
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.PhoneNumbers
import app.ultron.assistant.core.phone.asPhoneNumber
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.routine.IfThen
import app.ultron.assistant.core.routine.IfThens
import app.ultron.assistant.core.routine.WhenKind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.di.MainScope
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private fun off(hebrew: String, english: String) = LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras.")

/** A message for a later time. The exact words, person, app and time are shown, and only that is ever sent. The AI is never offered this. */
class ScheduleMessageActions @Inject constructor(
    private val rules: IfThens, private val contacts: Contacts, private val sender: MessageSender, private val alerts: Alerts, private val usual: UsualApps, private val settings: SettingsStore,
    private val device: DeviceState, private val scheduler: Scheduler, private val driving: DrivingState,
) : ActionGroup {
    private fun rule(to: Recipient, app: ChatApp, message: String, at: LocalDateTime) =
        IfThen(kind = WhenKind.TIME.name, time = at.toMillis(), toName = to.name, toNumber = to.number.orEmpty(), app = app.name, text = message, once = true, until = at.toMillis() + IfThens.LATE + 60_000)

    private fun values(to: Recipient, app: ChatApp, message: String, at: LocalDateTime?) = buildMap<String, Any> { put("contact", to.name); to.number?.let { put("number", it) }; put("app", app.name); put("message", message); put("at", at?.toString() ?: NOW) }

    private suspend fun app(to: Recipient, said: ChatApp?): ChatApp = said ?: usual.of(to.name)?.takeIf(sender::installed) ?: if (sender.installed(ChatApp.WHATSAPP)) ChatApp.WHATSAPP else ChatApp.SMS

    /** The name is the longest beginning of the text that is really in the contacts. */
    private suspend fun people(said: SaidMessage, mayRead: Boolean): Triple<List<Recipient>, String, String>? {
        val writers = alerts.now.value.filter { it.isMessage }
        if (said.who.isNotEmpty()) return Triple(asPhoneNumber(said.who)?.let { listOf(Recipient(it, it)) } ?: findRecipients(said.who, contacts, mayRead, writers), said.text, said.whole)
        val words = said.text.split(' ')
        for (size in minOf(3, words.size - 1) downTo 1) {
            val name = words.take(size).joinToString(" ").trim(',')
            val found = findRecipients(name, contacts, mayRead, writers).filter { one -> size == 1 || words.take(size).all { word -> one.name.contains(word.trim(','), ignoreCase = true) } }
            if (found.isNotEmpty()) return Triple(found, words.drop(size).joinToString(" "), said.whole.split(' ').drop(size).joinToString(" "))
        }
        return null
    }

    /** "Send Dani that I am coming" is written "I am coming". */
    private fun bare(text: String) = THAT.replace(text, "")

    private suspend fun prepare(given: Arguments): Preparation {
        if (!settings.current().sendLater) return Preparation.NotUnderstood(off("הודעות מתוזמנות", "Scheduled messages"))
        val now = scheduler.localNow()
        // Changed on the screen of the scheduled messages.
        if (given.values["replaces"] != null) {
            val at = saidTime(given.text("at").trim().replace(ISO, "$1T$2"), now)?.takeIf { !it.onlyDay }?.time ?: return rejected("לא הבנתי את השעה. אפשר לכתוב: מחר בשמונה.", "I did not understand the time. You can write: tomorrow at 8.")
            if (at <= now) return rejected("השעה הזו כבר עברה.", "That time has already passed.")
            if (MemoryRepository.looksSecret(given.text("message"))) return secret
            val words = rule(Recipient(given.text("contact"), given.textOrNull("number")), ChatApp.valueOf(given.text("app")), given.text("message"), at).words()
            return Preparation.Ready(given.values + ("at" to at.toString()), LocalizedText("${words.hebrew}\nלשמור?", "${words.english}\nSave it?"))
        }
        val said = MessageLater.read(given.text("said"), now) ?: return Preparation.NotUnderstood(LocalizedText("לא הבנתי למי ומתי לשלוח.", "I did not understand to whom and when to send."))
        if (said.time > now.plusDays(MOST_DAYS)) return rejected("אפשר לתזמן עד שנה קדימה.", "Up to one year ahead is possible.")
        val mayRead = device.isGranted(AppPermission.CONTACTS)
        val (found, first, second) = people(said, mayRead) ?: return Preparation.NotUnderstood(LocalizedText("לא מצאתי את האיש הזה באנשי הקשר.", "I could not find this person in your contacts."))
        val message = bare(first); val whole = bare(second)
        if (found.isEmpty()) return Preparation.NotUnderstood(LocalizedText("לא מצאתי את ${said.who} באנשי הקשר.", "I could not find ${said.who} in your contacts."))
        if (message.isBlank() || EMPTY.matches(message)) return Preparation.NotUnderstood(LocalizedText("מה לכתוב בהודעה?", "What should the message say?"))
        if (MemoryRepository.looksSecret(whole)) return secret
        said.app?.let { if (!sender.installed(it)) return rejected("${it.hebrew} לא מותקן בטלפון.", "${it.english} is not on this phone.") }
        if ((said.app == ChatApp.SMS || found.any { app(it, said.app) == ChatApp.SMS }) && !device.isGranted(AppPermission.SMS)) return rejected("כדי לשלוח SMS צריך הרשאה: הגדרות > הרשאות.", "Sending SMS needs a permission: Settings > Permissions.")
        if (found.size == 1 && !said.open) {
            val to = found[0]; val app = app(to, said.app); val words = rule(to, app, message, said.time).words()
            return Preparation.Ready(values(to, app, message, said.time), LocalizedText("${words.hebrew}\nלשמור?", "${words.english}\nSave it?"))
        }
        // The time at the end may belong to the message, and only the user knows. Every answer shows all of it, and picking one is the yes.
        val options = found.take(3).flatMap { to ->
            val app = app(to, said.app); val words = rule(to, app, message, said.time).words(); val name = listOfNotNull(to.name, to.number).distinct().joinToString(" ")
            listOfNotNull(
                Choice(words, values(to, app, message, said.time)),
                if (said.open) Choice(LocalizedText("עכשיו, ל-$name ב-${app.hebrew}: \"$whole\"", "Now, to $name with ${app.english}: \"$whole\""), values(to, app, whole, null)) else null,
            )
        }
        return Preparation.Choose(LocalizedText("מה לעשות? בחירה מאשרת בדיוק את מה שכתוב.", "Which one? Choosing approves exactly what it says."), options)
    }

    override val actions: List<UltronAction> = listOf(
        action("message_schedule", "הודעה מתוזמנת", "Sends a message to a person at a later time", text("said", "ההודעה והזמן", "The whole sentence of the user", required = false), unlock = true, confirm = true, prepare = ::prepare) { chosen ->
            val to = Recipient(chosen.text("contact"), chosen.textOrNull("number")); val app = ChatApp.valueOf(chosen.text("app")); val message = chosen.text("message")
            if (chosen.text("at") == NOW) {
                if (driving.on.value && app != ChatApp.SMS) return@action failed("בנהיגה אני לא נוגע במסך.", "While driving I do not touch the screen.")
                return@action if (sender.send(app, to, message) == SendResult.SENT) { usual.sent(to.name, app); done("שלחתי ל-${to.name}.", "Sent to ${to.name}.") } else failed("לא הצלחתי לשלוח ל-${to.name}. כדאי לבדוק ב-${app.hebrew}.", "I could not send it to ${to.name}. Please check ${app.english}.")
            }
            val at = LocalDateTime.parse(chosen.text("at"))
            if (at <= scheduler.localNow()) return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            val old = chosen.numberOrNull("replaces")?.toLong()?.let { id -> rules.allNow().find { it.id == id } ?: return@action failed("ההודעה הקודמת כבר לא מחכה.", "The earlier message is not waiting any more.") }
            rules.save(rule(to, app, message, at))
            old?.let { rules.cancel(it) }
            if (app == ChatApp.SMS) done("שמרתי. אפשר לשנות ולבטל בלשונית המוח.", "Saved. You can change or cancel it in the Brain tab.")
            else done("שמרתי. אם הטלפון יהיה נעול אז, תגיע התראה, ואשלח כשנוגעים בה. אפשר לשנות ולבטל בלשונית המוח.", "Saved. If the phone is locked then, a notification comes, and I send when you tap it. You can change or cancel it in the Brain tab.")
        },
        action("messages_scheduled", "אילו הודעות מתוזמנות", "Lists the messages that wait for their time", unlock = true) {
            val all = rules.allNow().filter { it.scheduled }
            if (all.isEmpty()) done("אין הודעות מתוזמנות.", "There are no scheduled messages.") else ActionResult.Done(LocalizedText(all.joinToString("\n") { it.words().hebrew }, all.joinToString("\n") { it.words().english }), isPrivate = true)
        },
    )

    private companion object {
        const val NOW = "now"
        const val MOST_DAYS = 366L
        val THAT = Regex("""^(?:that (?=i\b|we\b|you\b)|ש(?=(?:אני|אנחנו|הוא|היא|הם|הן|אין|יש) ))""", RegexOption.IGNORE_CASE)
        val EMPTY = Regex("""(?:a |the )?(?:message|text|whatsapp|sms)|הודעה|הודעת.*|וואטסאפ|סמס""", RegexOption.IGNORE_CASE)
        val ISO = Regex("""^(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2})$""")
        val secret = rejected("זה נראה כמו סיסמה או קוד, ואת זה אני לא שולח.", "This looks like a password or a code, and I do not send those.")
    }
}

/** The last download, whose number this is, a bedtime story, saved answers and big text. */
class DailyActions @Inject constructor(
    private val downloads: Downloads, private val numbers: PhoneNumbers, private val calls: CallHistory, private val names: CallName, private val kept: KeptAnswers,
    private val settings: SettingsStore, private val device: DeviceState, private val gate: Gate, private val scheduler: Scheduler, private val speaker: Speaker, private val profile: CurrentProfile, private val people: app.ultron.assistant.core.profile.Profiles,
    @param:MainScope private val scope: CoroutineScope,
) : ActionGroup {
    private fun moment(millis: Long) = Say.moment(LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()), scheduler.localNow().toLocalDate())

    /** Only from the user's own contacts and calls. Nothing is looked up anywhere else. */
    private suspend fun about(number: String): ActionResult {
        val name = numbers.name(number)
        val last = if (device.isGranted(AppPermission.CALL_LOG)) calls.since(System.currentTimeMillis() - 365 * 86_400_000L).firstOrNull { it.seconds > 0 && PhoneNumbers.same(it.number, number) } else null
        val talk = last?.let { moment(it.at) }.let { if (it != null) LocalizedText("דיברתם לאחרונה ${it.hebrew}.", "You last talked ${it.english}.") else if (device.isGranted(AppPermission.CALL_LOG)) LocalizedText("אין שיחה איתו בשנה האחרונה.", "There was no talk in the last year.") else LocalizedText("", "") }
        val who = if (name != null) LocalizedText("$number שמור אצלך בתור $name.", "$number is saved as $name.") else LocalizedText("$number לא נמצא באנשי הקשר שלך.", "$number is not in your contacts.")
        val offer = if (name == null) LocalizedText("כדי לשמור אפשר להגיד: תשמור את המספר $number בתור, ואת השם.", "To save it, say: save the number $number as, and the name.") else LocalizedText("", "")
        return ActionResult.Done(LocalizedText(listOf(who, talk, offer).map { it.hebrew }.filter(String::isNotEmpty).joinToString(" "), listOf(who, talk, offer).map { it.english }.filter(String::isNotEmpty).joinToString(" ")), isPrivate = true)
    }

    override val actions: List<UltronAction> = listOf(
        action("download_open", "פתיחת ההורדה האחרונה", "Opens the last file that was downloaded, with the app that fits", unlock = true) {
            if (!settings.current().lastDownload) return@action ActionResult.NotUnderstood(off("ההורדה האחרונה", "Last download"))
            val one = downloads.last() ?: return@action if (downloads.page()) done("אנדרואיד לא מראה לי את ההורדה. פתחתי את דף ההורדות של הטלפון.", "Android does not show me the download. I opened the phone's downloads page.") else failed("לא מצאתי הורדות.", "I found no downloads.")
            if (one.installs) return@action failed("ההורדה האחרונה היא אפליקציה: ${one.name}. אני לא מתקין אפליקציות.", "The last download is an app: ${one.name}. I do not install apps.")
            moment(one.time).let { at -> if (downloads.open(one)) done("פותח את ${one.name}, ${at.hebrew}. אם ירד קובץ חדש יותר, אפשר להגיד: תראה את ההורדות.", "Opening ${one.name}, ${at.english}. If a newer file came, say: show my downloads.") else failed("אין אפליקציה שפותחת את ${one.name}.", "No app opens ${one.name}.") }
        },
        action("downloads_show", "ההורדות שלי", "Opens the phone's own page of downloaded files", unlock = true) {
            if (!settings.current().lastDownload) return@action ActionResult.NotUnderstood(off("ההורדה האחרונה", "Last download"))
            if (downloads.page()) done("ההורדות.", "Your downloads.") else failed("לא מצאתי את דף ההורדות.", "I found no downloads page.")
        },
        action(
            "number_who", "של מי המספר", "Tells whose phone number this is, only from the user's own contacts and calls", text("number", "המספר", "The number, if the user said one", required = false), text("from", "מאיפה", "One of: screen, call", required = false),
            permissions = setOf(AppPermission.CONTACTS), unlock = true,
            prepare = prepare@{ given ->
                if (!settings.current().whoseNumber) return@prepare Preparation.NotUnderstood(off("של מי המספר", "Whose number"))
                given.textOrNull("number")?.let { said -> return@prepare asPhoneNumber(said)?.takeIf { PhoneNumbers.digits(it).length >= 3 }?.let { Preparation.Ready(mapOf("number" to it)) } ?: Preparation.NotUnderstood(LocalizedText("זה לא נראה כמו מספר טלפון.", "That does not look like a phone number.")) }
                val seen = if (given.textOrNull("from") == "call" || !device.isGranted(AppPermission.ACCESSIBILITY)) emptyList() else numbers.onScreen().orEmpty()
                if (seen.size > 1) return@prepare Preparation.Choose(LocalizedText("איזה מספר?", "Which number?"), seen.map { Choice(it, mapOf("number" to it)) })
                val number = seen.firstOrNull() ?: if (device.isGranted(AppPermission.CALL_LOG)) calls.since(System.currentTimeMillis() - 7 * 86_400_000L).firstOrNull { it.number.isNotBlank() }?.number else null
                if (number == null) rejected("לא מצאתי מספר על המסך או בשיחה האחרונה.", "I found no number on the screen or in the last call.") else Preparation.Ready(mapOf("number" to number))
            },
        ) { about(it.text("number")) },
        action("story_tell", "סיפור לפני השינה", "Tells a calm bedtime story, made on the phone", text("topic", "על מה", "What the story is about", required = false)) { given ->
            // Outside Kids Mode the AI tells whatever is asked, unless there is no internet.
            if (!settings.current().kidStories) return@action ActionResult.NotUnderstood(off("סיפורים לילדים", "Stories for kids"))
            if (!gate.kids && device.isOnline()) return@action ActionResult.NotUnderstood(LocalizedText("את הסיפור הזה מספרים במצב ילדים.", "This story is told in Kids Mode."))
            val topic = given.textOrNull("topic"); val hero = topic?.let(Stories::hero)
            val name = CallName.read(settings.current().kidNames)["${profile.id.value}"]?.takeIf { gate.kids } ?: people.state.value.now.name.trim().takeIf { gate.kids && it.isNotEmpty() }
            val told = hero ?: Stories.HEROES.random()
            val pick = kotlin.random.Random.nextInt()
            val note = if (topic != null && hero == null) LocalizedText("על זה עוד אין לי סיפור, אז הנה סיפור אחר.\n\n", "I have no story about that yet, so here is another one.\n\n") else LocalizedText("", "")
            night()
            ActionResult.Done(LocalizedText(note.hebrew + Stories.tell(told, name, true, kotlin.random.Random(pick)), note.english + Stories.tell(told, name, false, kotlin.random.Random(pick))))
        },
        action("big_text", "טקסט גדול", "Turns Ultron's own big text mode on or off", flag("on", "להפעיל", "true to turn it on")) {
            val on = it.flag("on"); settings.update { set -> set.copy(bigText = on) }
            if (on) done("המסכים שלי גדולים ופשוטים עכשיו.", "My screens are big and simple now.") else done("חזרתי למסכים הרגילים.", "Back to the normal screens.")
        },
        action("answers_forget", "מחיקת תשובות שמורות", "Deletes the answers that are kept on the phone") { kept.clear(); done("מחקתי את התשובות השמורות.", "The saved answers are deleted.") },
    )

    /** The dim look lasts as long as the voice. */
    private fun night() = scope.launch {
        Stories.telling.value = true
        try {
            // The answer is shown first, and only then read aloud. A typed request may not be read at all.
            withTimeoutOrNull(6_000) { speaker.speaking.first { it } }
            withTimeoutOrNull(12 * 60_000L) { speaker.speaking.first { !it } }
        } finally { Stories.telling.value = false }
    }
}
