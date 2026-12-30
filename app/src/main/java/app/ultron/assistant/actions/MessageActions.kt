package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.ActionParameter
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatMessageDao
import app.ultron.assistant.core.messages.IncomingMessages
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.SendResult
import app.ultron.assistant.core.messages.VoiceNotes
import app.ultron.assistant.core.messages.findRecipients
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.asPhoneNumber
import app.ultron.assistant.core.settings.LockedReading
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject

/** What stands in the notifications, without codes, bank messages and muted apps. */
internal fun visible(alerts: List<Alert>, muted: Set<String>): Pair<List<Alert>, Int> {
    val allowed = alerts.filter { it.app !in muted && it.lines.isNotEmpty() }
    val clean = allowed.mapNotNull { alert ->
        alert.copy(lines = alert.lines.filterNot { MessageFilter.isPrivate(alert.app, alert.title, "${it.sender} ${it.text}") || MessageFilter.hasCode(it.text) }).takeIf { it.lines.isNotEmpty() }
    }
    return clean to allowed.sumOf { it.lines.size } - clean.sumOf { it.lines.size }
}

/** "WhatsApp: Dani, 2 messages: Hi. Are you there?" */
internal fun describe(alerts: List<Alert>, language: Language): String {
    val hebrew = language == Language.HEBREW
    return alerts.groupBy { it.appName }.entries.joinToString("\n") { (app, all) ->
        val parts = all.map { alert ->
            val lines = alert.lines.takeLast(MOST_LINES)
            val more = alert.lines.size - lines.size
            val said = lines.joinToString(" ") { line ->
                val text = line.text.take(MOST_LETTERS).let { if (it.last().isLetterOrDigit()) "$it." else it }
                if (alert.isGroup && line.sender != alert.title) "${line.sender}: $text" else text
            }
            val name = IncomingMessages.cleanTitle(alert.title)
            val count = if (more > 0) if (hebrew) " (ועוד $more)" else " (and $more more)" else ""
            if (alert.isMessage) if (hebrew) "$name כתב/ה$count: $said" else "$name wrote$count: $said" else "$name$count: $said"
        }
        "$app:\n" + parts.joinToString("\n")
    }
}

private const val MOST_LINES = 4
private const val MOST_LETTERS = 200

class NotificationActions @Inject constructor(
    private val alerts: Alerts,
    private val settings: SettingsStore,
    private val keys: ApiKeyStore,
    private val summarizer: Summarizer,
    private val device: DeviceState,
) : ActionGroup {
    private val needed = setOf(AppPermission.NOTIFICATION_ACCESS)

    private suspend fun pick(who: String?): Pair<List<Alert>, Int> {
        val (all, hidden) = visible((alerts.now.value + alerts.held()).distinctBy { it.key }, settings.current().mutedApps)
        if (who == null) return all to hidden
        val fits = NameMatcher.find(who, all) { listOf(IncomingMessages.cleanTitle(it.title), it.appName) + it.lines.map { line -> line.sender } }
            .ifEmpty { ChatApp.named(who)?.let { app -> all.filter { it.app in app.packages } }.orEmpty() }
        return fits to 0
    }

    private fun tell(found: List<Alert>, hidden: Int): ActionResult {
        fun text(language: Language): String {
            val hebrew = language == Language.HEBREW
            val rest = if (hidden == 0) "" else if (hebrew) "\nהסתרתי $hidden הודעות עם קודים או מהבנק." else "\nI hid $hidden messages with codes or from a bank."
            return (if (found.isEmpty()) if (hebrew) "אין התראות חדשות." else "No new notifications." else describe(found, language)) + rest
        }
        return ActionResult.Done(LocalizedText(text(Language.HEBREW), text(Language.ENGLISH)), isPrivate = true)
    }

    /** Anyone nearby can ask a locked phone, so the user decides what it may say. */
    private suspend fun lockedStep(values: Map<String, Any>): Preparation = when (settings.current().lockedReading) {
        LockedReading.FULL -> Preparation.Ready(values)
        LockedReading.NAMES -> Preparation.Ready(values + ("names" to true))
        LockedReading.OFF -> if (device.unlock()) Preparation.Ready(values) else rejected("הטלפון נשאר נעול, אז לא הקראתי דבר.", "The phone stayed locked, so I read nothing.")
    }

    private fun names(found: List<Alert>): ActionResult {
        val who = found.map { "${IncomingMessages.cleanTitle(it.title)} (${it.appName})" }.distinct().joinToString(", ")
        return if (who.isEmpty()) ActionResult.Done(LocalizedText("אין התראות חדשות.", "No new notifications."), isPrivate = true)
        else ActionResult.Done(LocalizedText("יש התראות מ: $who. התוכן מוסתר כשהטלפון נעול.", "You have notifications from: $who. The text is hidden while the phone is locked."), isPrivate = true)
    }

    private suspend fun mayAskCloud(): Preparation {
        val now = settings.current()
        val found = pick(null).first
        val worthIt = found.sumOf { it.lines.size } > 3 && keys.hasKey.value && device.isOnline()
        if (now.alertsToCloud == null && worthIt) {
            // Asked once. Only the user can answer this, never the AI.
            return Preparation.Choose(
                LocalizedText(
                    "יש הרבה התראות. לשלוח את התוכן שלהן ל-Gemini כדי לקבל סיכום קצר? קודים והודעות מהבנק לא נשלחים. אפשר לשנות בפרטיות.",
                    "There are many notifications. Send their text to Gemini for a short summary? Codes and bank messages are not sent. You can change this in Privacy.",
                ),
                listOf(Choice(LocalizedText("כן, לסכם עם Gemini", "Yes, summarize with Gemini"), mapOf("cloud" to true, "answered" to true)), Choice(LocalizedText("לא, רק להקריא בטלפון", "No, only read them on the phone"), mapOf("cloud" to false, "answered" to true))),
            )
        }
        return Preparation.Ready(mapOf("cloud" to (now.alertsToCloud == true && worthIt)))
    }

    override val actions: List<UltronAction> = listOf(
        action("messages_missed", "מה פספסתי", "Tells the user what their new notifications say, by app and person. The content is shown only on the phone", permissions = needed, lockChoice = true, prepare = { if (device.isLocked()) lockedStep(emptyMap()) else mayAskCloud() }) { chosen ->
            if (chosen.values["names"] == true) return@action names(pick(null).first)
            val cloud = chosen.values["cloud"] == true
            if (chosen.values["answered"] == true) settings.update { it.copy(alertsToCloud = cloud) }
            val (found, hidden) = pick(null)
            val language = if (AppLanguage.isHebrew()) Language.HEBREW else Language.ENGLISH
            val short = if (cloud && found.isNotEmpty()) summarizer.summarize("a list of phone notifications", describe(found, language), language, "Say who wrote what, grouped by app and person, most important first, in at most six short sentences.") else null
            if (short != null) ActionResult.Done(LocalizedText(short, short), isPrivate = true) else tell(found, hidden)
        },
        action(
            "messages_read", "הקראת הודעות", "Reads the new notifications from one person or app. The content is shown only on the phone",
            text("from", "ממי או מאיזו אפליקציה", "A person or an app", required = false), permissions = needed, lockChoice = true,
            prepare = { arguments -> if (device.isLocked()) lockedStep(arguments.values) else Preparation.Ready(arguments.values) },
        ) { chosen ->
            val who = chosen.textOrNull("from")
            if (chosen.values["names"] == true) return@action names(pick(who).first)
            val (found, hidden) = pick(who)
            if (found.isEmpty() && who != null) ActionResult.Done(LocalizedText("אין הודעות חדשות מ-$who.", "Nothing new from $who."), isPrivate = true) else tell(found, hidden)
        },
        action(
            "message_reply", "תשובה להודעה", "Answers the newest message of a person, straight from its notification",
            text("contact", "למי", "Who to answer. Leave out for the newest message", required = false), text("message", "התשובה", "The answer, in the user's words"),
            permissions = needed, unlock = true, confirm = true, prepare = ::prepareReply,
        ) { chosen ->
            if (alerts.reply(chosen.text("key"), chosen.text("message"))) done("עניתי.", "Answered.")
            else failed("ההתראה כבר לא שם, אז לא שלחתי דבר.", "The notification is gone, so nothing was sent.")
        },
        action(
            "notifications_dismiss", "ניקוי התראות", "Removes notifications of one app or person, or all of them",
            text("from", "ממי או מאיזו אפליקציה", "A person or an app. Leave out for all", required = false), permissions = needed, unlock = true,
            prepare = { arguments ->
                val who = arguments.textOrNull("from")
                val all = (alerts.now.value + alerts.held()).distinctBy { it.key }
                val found = if (who == null) all else NameMatcher.find(who, all) { listOf(IncomingMessages.cleanTitle(it.title), it.appName) }
                if (found.isEmpty()) rejected("אין מה לנקות.", "There is nothing to clear.")
                else Preparation.Ready(mapOf("keys" to found.joinToString("\n") { it.key }, "count" to found.size))
            },
        ) { chosen ->
            chosen.text("keys").split('\n').forEach(alerts::dismiss)
            chosen.number("count").toInt().let { count -> done("ניקיתי $count התראות.", if (count == 1) "Cleared 1 notification." else "Cleared $count notifications.") }
        },
    )

    private fun prepareReply(arguments: Arguments): Preparation {
        val open = alerts.now.value.filter { it.canReply && it.isMessage }
        val who = arguments.textOrNull("contact")
        val found = if (who == null) open.take(1) else NameMatcher.find(who, open) { listOf(IncomingMessages.cleanTitle(it.title)) }
        val message = arguments.text("message")
        fun values(alert: Alert) = mapOf("key" to alert.key, "message" to message)
        return when (found.size) {
            0 -> Preparation.NotUnderstood(LocalizedText("אין התראה שאפשר לענות עליה.", "There is no notification to answer."))
            1 -> {
                val name = IncomingMessages.cleanTitle(found[0].title)
                Preparation.Ready(values(found[0]), LocalizedText("לענות ל-$name ב-${found[0].appName}: \"$message\"?", "Answer $name in ${found[0].appName}: \"$message\"?"))
            }
            else -> Preparation.Choose(
                LocalizedText("למי לענות \"$message\"?", "Who should get \"$message\"?"),
                found.take(6).map { Choice("${IncomingMessages.cleanTitle(it.title)} · ${it.appName}", values(it)) },
            )
        }
    }
}

class SendActions @Inject constructor(
    private val contacts: Contacts,
    private val alerts: Alerts,
    private val sender: MessageSender,
    private val saved: ChatMessageDao,
    private val notes: VoiceNotes,
    private val device: DeviceState,
    private val lists: app.ultron.assistant.core.lists.Lists,
    private val driving: app.ultron.assistant.core.drive.DrivingState = app.ultron.assistant.core.drive.DrivingState(),
    private val style: app.ultron.assistant.core.mind.WritingStyle? = null,
    private val where: app.ultron.assistant.core.info.WhereIAm? = null,
    private val settings: SettingsStore? = null,
    private val usual: app.ultron.assistant.core.names.UsualApps? = null,
) : ActionGroup {
    private val contact = text("contact", "למי", "A contact's name, or a number")
    private val appName = text("app", "באיזו אפליקציה", "One of: whatsapp, sms, telegram. The one that is usual for this person when left out", required = false)

    private val knownNumber = text("number", "מספר", "The number, when it is already known", required = false)
    private val inChat = ActionParameter("in_chat", ParameterType.BOOLEAN, LocalizedText("מתוך הצ'אט הפתוח", "Used only by the Messages screen"), required = false)

    private fun app(arguments: Arguments): ChatApp? = arguments.textOrNull("app").let { if (it == null) if (sender.installed(ChatApp.WHATSAPP)) ChatApp.WHATSAPP else ChatApp.SMS else ChatApp.named(it) }

    private suspend fun choose(arguments: Arguments, question: (String, ChatApp) -> LocalizedText): Preparation {
        val wanted = arguments.text("contact")
        val app = app(arguments) ?: return Preparation.NotUnderstood(LocalizedText("אני שולח בוואטסאפ, SMS או טלגרם.", "I can send with WhatsApp, SMS or Telegram."))
        if (!sender.installed(app)) return rejected("${app.hebrew} לא מותקן בטלפון.", "${app.english} is not on this phone.")
        if (app == ChatApp.SMS && !device.isGranted(AppPermission.SMS)) return rejected("כדי לשלוח SMS צריך הרשאה: הגדרות > הרשאות.", "Sending SMS needs a permission: Settings > Permissions.")
        // Nobody named an app, so it is the one that is usually used with this person.
        val left = arguments.textOrNull("app") == null && arguments.values["in_chat"] != true
        suspend fun fits(to: Recipient): ChatApp = (if (left) usual?.of(to.name) else null)?.takeIf { sender.installed(it) && (it != ChatApp.SMS || to.number != null && device.isGranted(AppPermission.SMS)) } ?: app
        fun values(to: Recipient, with: ChatApp = app) = arguments.values - "app" + mapOf("contact" to to.name, "app" to with.name) + (to.number?.let { mapOf("number" to it) } ?: emptyMap())
        // Tapped Send in the open chat of the Messages tab.
        val clear = arguments.values["in_chat"] == true
        // Outside the open chat the number may come from the AI, so the question shows where it really goes.
        arguments.textOrNull("number")?.let { return Preparation.Ready(values(Recipient(wanted, it)), question(if (clear || wanted == it) wanted else "$wanted ($it)", app), clear) }
        asPhoneNumber(wanted)?.let { return Preparation.Ready(values(Recipient(wanted, it)), question(it, app), clear) }
        val mayRead = device.isGranted(AppPermission.CONTACTS)
        val found = findRecipients(wanted, contacts, mayRead, alerts.now.value.filter { it.app in app.packages })
        return when {
            found.isEmpty() && !mayRead -> rejected("כדי למצוא את $wanted אני צריך הרשאה לאנשי הקשר: הגדרות > הרשאות.", "To find $wanted I need the contacts permission: Settings > Permissions.")
            found.isEmpty() -> Relation.unknown(wanted)?.let { Preparation.Rejected(it) } ?: Preparation.NotUnderstood(LocalizedText("לא מצאתי את $wanted באנשי הקשר.", "I could not find $wanted in your contacts."))
            found.size == 1 -> fits(found[0]).let { Preparation.Ready(values(found[0], it), question(found[0].name, it), clear) }
            else -> Preparation.Choose(
                question(wanted, app), found.take(6).map { val with = fits(it); Choice(listOfNotNull(it.name, it.number, if (with != app) with.english else null).joinToString(" · "), values(it, with), question(listOfNotNull(it.name, it.number?.let { number -> "($number)" }).joinToString(" "), with)) },
            )
        }
    }

    private suspend fun deliver(chosen: Arguments): ActionResult {
        val app = ChatApp.valueOf(chosen.text("app"))
        val to = recipient(chosen)
        if (driving.on.value && app != ChatApp.SMS) return failed("בנהיגה אני לא נוגע במסך. אפשר לענות להודעה שהגיעה, או לשלוח SMS.", "While driving I do not touch the screen. You can answer a message that came, or send an SMS.")
        val result = sender.send(app, to, chosen.text("message"))
        if (result == SendResult.SENT && app != ChatApp.SMS) {
            saved.add(ChatMessage(app = app, person = to.name, sender = "", text = chosen.text("message"), time = System.currentTimeMillis(), incoming = false, read = true))
        }
        if (result == SendResult.SENT) usual?.sent(to.name, app)
        return answer(result, app, to.name)
    }

    /** "תשלח הודעה לאמא אני בדרך": the longest known name is the person, and the rest is the message. With no rest, the words are asked for. */
    private suspend fun withoutWords(arguments: Arguments): Preparation {
        val said = arguments.text("contact").trim().split(Regex("\\s+"))
        val mayRead = device.isGranted(AppPermission.CONTACTS)
        for (length in minOf(said.size, 4) downTo 1) {
            val name = said.take(length).joinToString(" "); val rest = said.drop(length).joinToString(" ")
            if (findRecipients(name, contacts, mayRead, alerts.now.value).isEmpty()) continue
            return if (rest.isEmpty()) rejected("מה לכתוב ל-$name?", "What should I write to $name?")
            else choose(Arguments(arguments.values + ("contact" to name) + ("message" to rest))) { to, app -> LocalizedText("לשלוח ל-$to ב-${app.hebrew}: \"$rest\"?", "Send to $to with ${app.english}: \"$rest\"?") }
        }
        return choose(arguments) { to, _ -> LocalizedText("מה לכתוב ל-$to?", "What should I write to $to?") }
    }


    private fun recipient(chosen: Arguments) = Recipient(chosen.text("contact"), chosen.textOrNull("number"))

    private fun noteQuestion(words: String?) = { name: String, app: ChatApp ->
        if (words == null) LocalizedText("להתחיל הודעה קולית ל-$name ב-${app.hebrew}?", "Start a voice message to $name in ${app.english}?")
        else LocalizedText("להקליט ל-$name ב-${app.hebrew} הודעה קולית שאומרת \"$words\"?", "Record a voice message to $name in ${app.english} that says \"$words\"?")
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "message_send", "שליחת הודעה", "Sends a text message to a person with WhatsApp, SMS or Telegram",
            contact, text("message", "ההודעה", "The message, in the user's words. Always give it. It is read by the receiver, so \"tell Matan that he is late\" is \"you are late\" (\"אתה מאחר\"), unless he is someone else", required = false), appName, knownNumber, inChat,
            unlock = true, confirm = true,
            prepare = { arguments ->
                val message = arguments.textOrNull("message") ?: return@action withoutWords(arguments)
                choose(arguments) { name, app -> LocalizedText("לשלוח ל-$name ב-${app.hebrew}: \"$message\"?", "Send to $name with ${app.english}: \"$message\"?") }
            },
        ) { chosen -> deliver(chosen) },
        action(
            "list_send", "שליחת רשימה", "Sends everything on one of Ultron's lists to a person with WhatsApp, SMS or Telegram",
            contact, text("list", "רשימה", "The list. shopping for the shopping list, tasks for the tasks"), appName, knownNumber, text("message", "ההודעה", "Used only by Ultron", required = false),
            unlock = true, confirm = true,
            prepare = { arguments ->
                val list = lists.find(arguments.text("list")) ?: return@action Preparation.NotUnderstood(LocalizedText("אין רשימה בשם ${arguments.text("list")}.", "There is no list called ${arguments.text("list")}."))
                val title = listTitle(list)
                val open = lists.itemsOf(list).filter { !it.done }.map { it.text }
                if (open.isEmpty()) return@action rejected("רשימת ${title.hebrew} ריקה.", "The ${title.english} list is empty.")
                val hebrew = open.any { item -> item.any { it in 'א'..'ת' } }
                val words = (if (hebrew) "רשימת ${title.hebrew}:" else "${title.english} list:".replaceFirstChar(Char::uppercase)) + open.joinToString("") { "\n- $it" }
                choose(Arguments(arguments.values + mapOf("list" to list, "message" to words))) { name, app -> LocalizedText("לשלוח ל-$name ב-${app.hebrew} את זה?\n$words", "Send this to $name with ${app.english}?\n$words") }
            },
        ) { chosen -> deliver(chosen) },
        action(
            "message_draft", "טיוטה בסגנון שלך", "Writes a message to a person in the user's own style, from what the user wants to say. The user sees it before it is sent",
            contact, text("about", "מה להגיד", "What the message should say, in the user's words"), appName, knownNumber,
            unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                val draft = style?.draft(arguments.text("about")) ?: return@prepare rejected("זה לא זמין.", "This is not available.")
                val hint = if (draft.note) LocalizedText("", "") else LocalizedText("\nעוד לא למדתי את הסגנון שלך: הגדרות > תוספות חכמות.", "\nI do not know your style yet: Settings > Smart extras.")
                choose(Arguments(arguments + ("message" to draft.text))) { name, app -> LocalizedText("לשלוח ל-$name ב-${app.hebrew}: \"${draft.text}\"?${hint.hebrew}", "Send to $name with ${app.english}: \"${draft.text}\"?${hint.english}") }
            },
        ) { chosen -> deliver(chosen) },
        action(
            "location_send", "שליחת המיקום שלי", "Sends a map link to where the phone is now to one person. The user sees the place and the person first",
            contact, appName, knownNumber, permissions = setOf(AppPermission.LOCATION), unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                if (where == null || settings?.current()?.sendPlace != true) return@prepare rejected("קודם מפעילים את \"שליחת המיקום שלי\" בהגדרות > תוספות חכמות.", "First turn on \"Send my location\" in Settings > Smart extras.")
                val place = where.find() ?: return@prepare rejected("לא מצאתי איפה הטלפון. אולי המיקום כבוי.", "I could not find where the phone is. Location may be off.")
                val street = where.address(place, Language.HEBREW); val english = where.address(place, Language.ENGLISH) ?: street
                val about = if (where.precise) LocalizedText("", "") else LocalizedText(" זה מיקום משוער, עד כ-2 קילומטר.", " This is approximate, within about 2 kilometers.")
                val spot = LocalizedText(street ?: "כתובת לא ידועה, ${where.link(place)}", english ?: "address unknown, ${where.link(place)}")
                choose(Arguments(arguments.values + ("message" to where.link(place)))) { name, app -> LocalizedText("לשלוח ל-$name ב-${app.hebrew} את המיקום שלך: ${spot.hebrew}?${about.hebrew}", "Send $name your location with ${app.english}: ${spot.english}?${about.english}") }
            },
        ) { chosen -> deliver(chosen) },
        action(
            "message_invite", "הזמנה בהודעה", "Invites a person to something with a short message. The user sees the message first",
            contact, text("event", "למה מזמינים", "What the invitation is for, with the day if the user said it, such as: the movie on Thursday"), appName, knownNumber,
            unlock = true, confirm = true,
            prepare = { arguments ->
                val what = arguments.text("event").trim(' ', '.', '?', '!')
                val message = if (Language.dominant(what) == Language.HEBREW) "בא לך לבוא ל$what?" else "Do you want to come to $what?"
                choose(Arguments(arguments + ("message" to message))) { name, app -> LocalizedText("לשלוח ל-$name ב-${app.hebrew}: \"$message\"?", "Send to $name with ${app.english}: \"$message\"?") }
            },
        ) { chosen -> deliver(chosen) },
        action(
            "voice_note_send", "הודעה קולית", "Records a real voice message in WhatsApp or Telegram. With words, Ultron says them. Without words, the user speaks",
            contact, appName, text("words", "מה להגיד", "What the recording should say. Leave out when the user wants to speak", required = false), knownNumber, inChat,
            permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true, confirm = true,
            prepare = { arguments ->
                // Sending asks again, after the user heard the recording.
                if (app(arguments) == ChatApp.SMS) rejected("SMS לא יכול לשאת הקלטה. אפשר בוואטסאפ או בטלגרם.", "SMS cannot carry a recording. WhatsApp and Telegram can.")
                else choose(arguments, noteQuestion(arguments.textOrNull("words")))
            },
        ) { chosen ->
            val to = recipient(chosen)
            if (to.number == null) failed("בשביל זה אני צריך את המספר של ${to.name} באנשי הקשר.", "For this I need the number of ${to.name} in your contacts.")
            else {
                notes.start(ChatApp.valueOf(chosen.text("app")), to, chosen.textOrNull("words"))
                ActionResult.Done(LocalizedText("פותח את הצ'אט.", "Opening the chat."))
            }
        },
    )

    private fun answer(result: SendResult, app: ChatApp, name: String): ActionResult = when (result) {
        SendResult.SENT -> done("שלחתי ל-$name ב-${app.hebrew}.", "Sent to $name with ${app.english}.")
        SendResult.NOT_INSTALLED -> failed("${app.hebrew} לא מותקן בטלפון.", "${app.english} is not on this phone.")
        SendResult.NO_NUMBER -> failed("אין לי מספר טלפון תקין של $name, אז לא שלחתי דבר.", "I have no valid phone number for $name, so nothing was sent.")
        SendResult.NO_SCREEN_CONTROL -> failed("כדי ללחוץ על שליחה ב-${app.hebrew} צריך את שירות הנגישות: הגדרות > הרשאות.", "To press Send in ${app.english} I need the accessibility service: Settings > Permissions.")
        SendResult.CHAT_NOT_OPEN -> failed("לא ראיתי את הצ'אט עם כפתור שליחה ברור, אז לא לחצתי על כלום. ההודעה אולי מחכה שם לשליחה.", "I did not see the chat with a clear send button, so I pressed nothing. The message may be waiting there.")
        SendResult.FAILED -> failed("אני לא בטוח שההודעה נשלחה. כדאי לבדוק ב-${app.hebrew}.", "I am not sure that the message was sent. Please check ${app.english}.")
    }
}
