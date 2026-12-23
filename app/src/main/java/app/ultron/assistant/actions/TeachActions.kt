package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.teach.TaughtTask
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.core.teach.Teacher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Learning by watching, and repeating. */
class TeachActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val teacher: Teacher, private val taught: TaughtTasks, private val tasks: AppTasks, private val navigator: Navigator, private val settings: SettingsStore,
) : ActionGroup {
    private val needed = setOf(AppPermission.ACCESSIBILITY)
    private val name = text("name", "שם המשימה", "The name the user gave the task")

    private val off = rejected("הלימוד כבוי: הגדרות > תוספות חכמות.", "Teaching is off: Settings > Smart extras.")

    private suspend fun choose(arguments: Arguments): Preparation {
        val found = (arguments.values["id"] as? Number)?.let { listOfNotNull(taught.find(it.toLong())) } ?: taught.find(arguments.text("name"))
        if (found.isEmpty()) return Preparation.NotUnderstood(LocalizedText("לא לימדו אותי משימה בשם \"${arguments.text("name")}\".", "I was not taught a task called \"${arguments.text("name")}\"."))
        if (found.size > 1) return Preparation.Choose(LocalizedText("איזו משימה?", "Which task?"), found.take(6).map { Choice(it.name, arguments.values + ("id" to it.id.toInt())) })
        return Preparation.Ready(arguments.values + ("id" to found.single().id.toInt()))
    }
    private suspend fun Arguments.task(): TaughtTask? = taught.find(number("id").toLong())

    override val actions: List<UltronAction> = listOf(
        action("teach_start", "תלמד את זה", "Watches what the user does on the screen once, so that Ultron can repeat it later", permissions = needed, unlock = true, prepare = { if (settings.current().teachTasks) Preparation.Ready(it.values) else off }) {
            if (tasks.state.value.running) return@action failed("קודם צריך לסיים את המשימה שרצה.", "First the task that is running has to end.")
            teacher.start()
            done("אני מסתכל. עושים את זה פעם אחת, ואז לוחצים על סיום. סיסמאות לא נשמרות.", "I am watching. Do it once and then tap Done. Passwords are not saved.")
        },
        action("teach_stop", "סיום הלימוד", "Ends the watching and shows the steps", unlock = true) {
            if (!teacher.state.value.recording) return@action failed("אני לא לומד שום דבר עכשיו.", "I am not learning anything now.")
            teacher.finish()
            navigator.open("taught")
            context.openUltron()
            done("אלה הצעדים. נותנים להם שם ושומרים.", "Here are the steps. Give them a name and save.")
        },
        action("taught_open", "המשימות שלימדת", "Opens the tasks that the user taught", unlock = true) {
            navigator.open("taught")
            context.openUltron()
            done("אלה המשימות שלימדת אותי.", "Here are the tasks you taught me.")
        },
        action(
            "taught_run", "ביצוע משימה שלימדת", "Repeats a task that the user taught", name, text("part", "החלק שמשתנה", "What to use for the part that changes, such as the name of a person", required = false),
            permissions = needed, unlock = true,
            prepare = prepare@{ arguments ->
                if (!settings.current().teachTasks) return@prepare off
                val ready = choose(arguments)
                val id = (ready as? Preparation.Ready)?.arguments?.get("id") as? Number ?: return@prepare ready
                val task = taught.find(id.toLong()) ?: return@prepare ready
                when {
                    !task.approved -> rejected("המשימה הזאת הגיעה ממישהו אחר. קודם קוראים את הצעדים ומאשרים: הגדרות > משימות שלימדת.", "This task came from someone else. First read its steps and approve it: Settings > Taught tasks.")
                    task.parts.size > 1 -> rejected("במשימה הזאת יש כמה חלקים שמשתנים. מפעילים אותה מהמסך שלה.", "This task has several parts that change. Start it from its screen.")
                    task.parts.size == 1 && arguments.textOrNull("part") == null -> rejected("חסר ${task.parts[0]}. אומרים למשל: ${task.name} ל...", "The ${task.parts[0]} is missing. Say for example: ${task.name} to ...")
                    else -> ready
                }
            },
        ) { chosen ->
            val task = chosen.task() ?: return@action failed("המשימה כבר לא קיימת.", "The task no longer exists.")
            // A task picked from a list never went through prepare's checks, so they are repeated here.
            if (!settings.current().teachTasks) return@action failed("הלימוד כבוי: הגדרות > תוספות חכמות.", "Teaching is off: Settings > Smart extras.")
            if (!task.approved) return@action failed("המשימה הזאת הגיעה ממישהו אחר. קודם קוראים את הצעדים ומאשרים: הגדרות > משימות שלימדת.", "This task came from someone else. First read its steps and approve it: Settings > Taught tasks.")
            if (task.parts.size > 1) return@action failed("במשימה הזאת יש כמה חלקים שמשתנים. מפעילים אותה מהמסך שלה.", "This task has several parts that change. Start it from its screen.")
            if (task.parts.size == 1 && chosen.textOrNull("part") == null) return@action failed("חסר ${task.parts[0]}. אומרים למשל: ${task.name} ל...", "The ${task.parts[0]} is missing. Say for example: ${task.name} to ...")
            tasks.runTaught(task, task.parts.associateWith { chosen.textOrNull("part").orEmpty() })
            ActionResult.Done(LocalizedText("על זה.", "On it."))
        },
        action(
            "taught_delete", "מחיקת משימה שלימדת", "Deletes a task that the user taught", name, unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                val ready = choose(arguments)
                val id = (ready as? Preparation.Ready)?.arguments?.get("id") as? Number ?: return@prepare ready
                val task = taught.find(id.toLong()) ?: return@prepare ready
                Preparation.Ready(ready.arguments, LocalizedText("למחוק את \"${task.name}\"?", "Delete \"${task.name}\"?"))
            },
        ) { chosen -> chosen.task()?.let { taught.delete(it.id) }; done("מחקתי.", "Deleted.") },
    )
}
