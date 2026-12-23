package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.routine.IfThen
import app.ultron.assistant.core.routine.IfThens
import app.ultron.assistant.core.routine.LaterParser
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.WhenKind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.Lazy
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** "In 10 minutes turn off the lights." What needs a yes is only prepared, and asks at that time. The AI is never offered this. */
class WaitingActions @Inject constructor(
    private val rules: IfThens, private val commands: CommandEngine, private val scheduler: Scheduler, private val settings: SettingsStore, private val routines: Lazy<Routines>, private val registry: Lazy<ActionRegistry>,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("later_add", "פקודה למועד אחר", "Does one of the phone's commands at a later time", text("said", "הפקודה והזמן", "The whole sentence of the user"), unlock = true) { chosen ->
            if (!settings.current().laterOn) return@action failed("פקודות עם השהיה כבויות. מפעילים אותן בהגדרות > תוספות חכמות.", "Commands with a delay are off. Turn them on in Settings > Smart extras.")
            val now = scheduler.localNow()
            val later = commands.think { LaterParser.read(chosen.text("said"), now) { parse(it, now) } } ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי מה לעשות ומתי.", "I did not understand what to do and when."))
            if (later.time > now.plusDays(MOST_DAYS)) return@action failed("אפשר עד 30 ימים מראש. לכל שבוע מתאימה שגרה.", "This works up to 30 days ahead. For every week, make a routine.")
            routines.get().wrongLine(listOf(later.command))?.let { return@action failed("הפקודה הזאת לא יכולה לרוץ בלעדיך: $it", "This command cannot run without you: $it") }
            if (waiting().size >= MOST) return@action failed("כבר מחכות $MOST פקודות. אפשר לבטל אחת קודם.", "$MOST commands are waiting already. Cancel one first.")
            // Checked now, so that a missing permission or a lamp that does not exist is not found out only then.
            var asks = false
            for (call in commands.think { parse(later.command, now) }) when (val look = registry.get().preview(call.id, call.arguments)) {
                is Preview.Ready -> asks = asks || look.asks
                is Preview.Choose -> asks = true
                is Preview.Not -> when (look.result) {
                    // Locked now, or a loose match: it is tried again at that time.
                    is ActionResult.UnlockRequired -> asks = true
                    is ActionResult.NotUnderstood -> return@action failed("הפקודה הזאת לא תעבוד כאן: ${later.command}", "This command will not work here: ${later.command}")
                    else -> return@action look.result
                }
            }
            val at = later.time.toMillis()
            rules.save(IfThen(kind = WhenKind.TIME.name, time = at, command = later.command, once = true, until = at + IfThens.LATE + 60_000))
            val moment = Say.moment(later.time, now.toLocalDate())
            done(
                "${moment.hebrew}: ${later.command}." + if (asks) " זה דורש אישור, אז אשאל באותו רגע." else "",
                "${moment.english.replaceFirstChar(Char::uppercase)}: ${later.command}." + if (asks) " It needs a yes, so I will ask then." else "",
            )
        },
        action("later_list", "מה מתוזמן", "Tells which commands wait for their time", unlock = true) {
            val all = waiting()
            val timers = scheduler.items.first().count { it.enabled }
            val also = if (timers == 0) LocalizedText("", "") else LocalizedText(" יש גם $timers שעונים, טיימרים ותזכורות.", " There are also $timers alarms, timers and reminders.")
            if (all.isEmpty()) done("אין פקודות שמחכות.${also.hebrew}", "No commands are waiting.${also.english}")
            else ActionResult.Done(LocalizedText(all.joinToString("\n") { line(it).hebrew } + also.hebrew, all.joinToString("\n") { line(it).english } + also.english), isPrivate = true)
        },
        action("later_cancel", "ביטול פקודה שמחכה", "Cancels a command that waits for its time", text("about", "איזו", "Words of the command. Leave out for all", required = false), unlock = true) { chosen ->
            val about = chosen.textOrNull("about")
            val found = waiting().filter { about == null || fits(about, it.command) }
            // "Cancel the meeting" is for someone else.
            if (found.isEmpty()) return@action if (about == null) done("אין פקודות שמחכות.", "No commands are waiting.") else ActionResult.NotUnderstood(LocalizedText("אין פקודה כזאת שמחכה.", "No such command is waiting."))
            found.forEach { rules.cancel(it) }
            done("ביטלתי: ${found.joinToString(", ") { it.command }}.", "Cancelled: ${found.joinToString(", ") { it.command }}.")
        },
    )

    private suspend fun waiting() = rules.allNow().filter { it.later }.sortedBy { it.time }
    private fun line(rule: IfThen) = Say.moment(IfThen.at(rule.time), scheduler.localNow().toLocalDate()).let { LocalizedText("${it.hebrew}: ${rule.command}", "${it.english}: ${rule.command}") }

    companion object {
        private const val MOST = 20
        private const val MOST_DAYS = 30L

        /** Every word that says something is in the command. "The lights" fits "turn off the lights". */
        internal fun fits(about: String, command: String): Boolean {
            fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in SMALL }.map { it.removePrefix("ה").removeSuffix("s") }
            val all = words(command)
            return words(about).let { asked -> asked.isNotEmpty() && asked.all { one -> all.any { it == one || one.length > 2 && it.endsWith(one) } } }
        }
        private val SMALL = setOf("the", "my", "a", "to", "את", "של", "שלי", "command", "הפקודה")
    }
}
