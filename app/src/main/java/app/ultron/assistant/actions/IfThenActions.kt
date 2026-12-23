package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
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
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.findRecipients
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.routine.IfThen
import app.ultron.assistant.core.routine.IfThenParser
import app.ultron.assistant.core.routine.IfThens
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.SaidRule
import app.ultron.assistant.core.routine.TriggerKind
import app.ultron.assistant.core.routine.WhenKind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

/** "If Dani calls while I drive, tell him I'll call back." Saved only after a yes to the exact rule. The AI is never offered this. */
class IfThenActions @Inject constructor(
    private val rules: IfThens, private val commands: CommandEngine, private val contacts: Contacts, private val device: DeviceState, private val alerts: Alerts, private val sender: MessageSender,
    private val settings: SettingsStore, private val scheduler: Scheduler, private val places: PlaceBook, private val routines: Routines, private val navigator: Navigator,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("if_then_create", "כלל: אם קורה משהו", "Saves a rule such as: if Dani calls while I drive, tell him I'll call back", text("rule", "הכלל", "The whole sentence of the user"), unlock = true, confirm = true, prepare = ::prepare) { chosen ->
            val rule = read(chosen.text("rule")) ?: return@action failed("לא הבנתי את הכלל.", "I did not understand the rule.")
            val whole = build(rule, Recipient(chosen.textOrNull("who").orEmpty(), chosen.textOrNull("who_number")), Recipient(chosen.textOrNull("to").orEmpty(), chosen.textOrNull("to_number")), LocalDateTime.parse(chosen.text("now")))
            rules.save(whole)
            done("שמרתי. אפשר לבטל בלשונית המוח, או להגיד: תבטל את הכללים.", "Saved. You can cancel it in the Brain tab, or say: cancel my rules.")
        },
        action("if_then_list", "אילו כללים יש", "Tells which if-then rules are waiting", unlock = true) {
            val all = rules.allNow()
            if (all.isEmpty()) done("אין כללים שמחכים.", "No rules are waiting.")
            else ActionResult.Done(LocalizedText(all.joinToString("\n") { it.words().hebrew }, all.joinToString("\n") { it.words().english }), isPrivate = true)
        },
        action(
            "if_then_cancel", "ביטול כללים", "Cancels if-then rules: those about one person, or all of them", text("about", "על מי", "The person in the rule. Leave out for all", required = false), unlock = true, confirm = true,
            prepare = { arguments ->
                val about = arguments.textOrNull("about")
                val found = rules.allNow().filter { rule -> about == null || NameMatcher.find(about, listOf(rule)) { listOf(it.who, it.toName, it.command).filter(String::isNotEmpty) }.isNotEmpty() }
                if (found.isEmpty()) rejected("אין כלל כזה.", "There is no such rule.")
                else Preparation.Ready(mapOf("ids" to found.joinToString(",") { it.id.toString() }), LocalizedText("לבטל?\n${found.joinToString("\n") { it.words().hebrew }}", "Cancel?\n${found.joinToString("\n") { it.words().english }}"))
            },
        ) { chosen ->
            val ids = chosen.text("ids").split(',').map(String::toLong)
            rules.allNow().filter { it.id in ids }.forEach { rules.cancel(it) }
            done(if (ids.size == 1) "ביטלתי את הכלל." else "ביטלתי ${ids.size} כללים.", if (ids.size == 1) "The rule is cancelled." else "${ids.size} rules are cancelled.")
        },
    )

    private fun read(text: String) = IfThenParser.read(text, scheduler.localNow()) { commands.parse(it).isNotEmpty() }

    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun build(rule: SaidRule, who: Recipient, to: Recipient, now: LocalDateTime): IfThen {
        val same = rule.text.isNotEmpty() && rule.to.isEmpty()
        val person = if (same) who else to
        return IfThen(
            kind = rule.kind.name, who = who.name, number = who.number.orEmpty(), trigger = rule.trigger?.toJson().orEmpty(), time = rule.time?.millis() ?: 0, driving = rule.driving,
            toName = person.name, toNumber = person.number.orEmpty(), app = (rule.app ?: ChatApp.SMS).name, text = rule.text, command = rule.command, once = rule.once,
            until = if (rule.forever) 0 else maxOf((rule.until ?: now.plusHours(24)).millis(), (rule.time?.millis() ?: 0) + IfThens.LATE + 60_000),
        )
    }

    private suspend fun prepare(arguments: Arguments): Preparation {
        val said = arguments.text("rule")
        val rule = read(said) ?: return Preparation.NotUnderstood(LocalizedText("לא הבנתי את הכלל. אפשר להגיד למשל: אם דני מתקשר כשאני נוהג, תגיד לו שאחזור אליו.", "I did not understand the rule. You can say: if Dani calls while I'm driving, tell him I'll call back."))
        if (!settings.current().ifThen) return rejected("כללים כאלה כבויים. מפעילים אותם בהגדרות > תוספות חכמות.", "Such rules are off. Turn them on in Settings > Smart extras.")
        val now = scheduler.localNow()
        if (rule.until?.let { it <= now } == true) return rejected("הסוף של הכלל כבר עבר.", "The end of the rule has already passed.")
        if (MemoryRepository.looksSecret(rule.text)) return rejected("זה נראה כמו סיסמה או קוד, ואת זה אני לא שולח.", "This looks like a password or a code, and I do not send those.")
        if (rule.kind == WhenKind.CALL || rule.kind == WhenKind.MESSAGE) if (!device.isGranted(AppPermission.NOTIFICATION_ACCESS)) return rejected("כדי לדעת על שיחות והודעות צריך גישה להתראות: הגדרות > הרשאות.", "To know about calls and messages I need notification access: Settings > Permissions.")
        rule.trigger?.let { on ->
            if (on.kind == TriggerKind.ARRIVE || on.kind == TriggerKind.LEAVE) {
                if (places.find(on.name) == null) return rejected("אני לא מכיר את המקום \"${on.name}\". כשנמצאים שם אפשר להגיד: תזכור את המקום הזה בתור ${on.name}.", "I do not know the place \"${on.name}\". When you are there, say: remember this place as ${on.name}.")
                if (!device.isGranted(AppPermission.LOCATION_ALWAYS)) return rejected("בשביל מקומות צריך הרשאת מיקום תמידית: הגדרות > הרשאות.", "Places need the location permission for all the time: Settings > Permissions.")
            }
        }
        if (rule.command.isNotEmpty()) routines.wrongLine(listOf(rule.command))?.let { return rejected("הפקודה הזאת לא יכולה לרוץ בלעדיך: $it", "This command cannot run without you: $it") }
        val mayRead = device.isGranted(AppPermission.CONTACTS)
        suspend fun people(name: String) = findRecipients(name, contacts, mayRead, alerts.now.value.filter { it.isMessage }).take(6)
        fun unknown(name: String) = if (mayRead) rejected("לא מצאתי את $name באנשי הקשר.", "I could not find $name in your contacts.") else rejected("כדי למצוא את $name אני צריך הרשאה לאנשי הקשר: הגדרות > הרשאות.", "To find $name I need the contacts permission: Settings > Permissions.")
        val none = listOf(Recipient("", null))
        val who = if (rule.who.isEmpty()) none else people(rule.who).ifEmpty { return unknown(rule.who) }
        val to = if (rule.text.isEmpty() || rule.to.isEmpty()) none else people(rule.to).ifEmpty { return unknown(rule.to) }
        if (who.size > 1 && to.size > 1) return rejected("יש כמה אנשים בשמות האלה. צריך להגיד שמות מלאים.", "Several people have these names. Please say the full names.")
        // An answer goes into the chat of the message. Everything else goes by SMS, which also works on a locked phone.
        if (rule.text.isNotEmpty() && (rule.app ?: ChatApp.SMS) == ChatApp.SMS && !(rule.kind == WhenKind.MESSAGE && rule.to.isEmpty()) && !device.isGranted(AppPermission.SMS)) return rejected("כדי לשלוח SMS צריך הרשאה: הגדרות > הרשאות.", "Sending SMS needs a permission: Settings > Permissions.")
        rule.app?.let { if (!sender.installed(it)) return rejected("${it.hebrew} לא מותקן בטלפון.", "${it.english} is not on this phone.") }
        val severalCallers = who.size > 1
        fun option(who: Recipient, to: Recipient): Choice {
            val values = buildMap { put("rule", said); put("now", now.toString()); put("who", who.name); who.number?.let { put("who_number", it) }; put("to", to.name); to.number?.let { put("to_number", it) } }
            val words = build(rule, who, to, now).words()
            val person = if (severalCallers) who else to
            return Choice(listOfNotNull(person.name, person.number).joinToString(" · "), values, LocalizedText("זה הכלל:\n${words.hebrew}\nלשמור?", "This is the rule:\n${words.english}\nSave it?"))
        }
        val options = who.flatMap { one -> to.map { other -> option(one, other) } }
        if (options.size == 1) return Preparation.Ready(options[0].arguments, options[0].question!!)
        // With the name as it was said. Each answer shows who it really is, and picking one is the yes.
        val shown = build(rule, Recipient(rule.who, who.singleOrNull()?.number), Recipient(rule.to, to.singleOrNull()?.number), now).words()
        return Preparation.Choose(LocalizedText("זה הכלל:\n${shown.hebrew}\nעל מי מדובר? בחירה שומרת אותו.", "This is the rule:\n${shown.english}\nWho do you mean? Choosing one saves it."), options)
    }
}
