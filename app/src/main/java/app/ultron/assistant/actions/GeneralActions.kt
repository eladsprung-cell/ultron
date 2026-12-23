package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.general.Abilities
import app.ultron.assistant.core.general.Ability
import app.ultron.assistant.core.general.PlannedSteps
import app.ultron.assistant.core.general.Plans
import app.ultron.assistant.core.general.Prepared
import app.ultron.assistant.core.general.UnableList
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.Navigator
import javax.inject.Inject

/** Abilities that the user describes, and the list of what Ultron could not do. */
class GeneralActions @Inject constructor(
    private val plans: Plans, private val abilities: Abilities, private val unable: UnableList, private val commands: CommandEngine,
    private val settings: SettingsStore, private val texts: SpokenTexts, private val navigator: Navigator,
) : ActionGroup {
    private val name = text("name", "שם היכולת", "The name the user gave the ability")
    private val off = rejected("היכולות כבויות: הגדרות > תוספות חכמות.", "Abilities are off: Settings > Smart extras.")
    private fun missing(name: String) = Preparation.NotUnderstood(LocalizedText("אין יכולת בשם \"$name\".", "There is no ability called \"$name\"."))

    private suspend fun prepareNew(arguments: Arguments): Preparation {
        if (!settings.current().general) return off
        val called = arguments.text("name").trim()
        val what = arguments.text("commands")
        if (called.length !in 2..Abilities.MOST_NAME) return rejected("השם צריך להיות בין 2 ל-${Abilities.MOST_NAME} אותיות.", "The name needs 2 to ${Abilities.MOST_NAME} letters.")
        if (MemoryRepository.looksSecret(what)) return rejected("אני לא שומר סיסמאות וקודים.", "I do not save passwords or codes.")
        // Otherwise a well known command would suddenly do something else. "Movie time" only sounds like a scene of the home.
        if (abilities.find(called) == null && commands.think { parse(called) }.any { !it.id.startsWith("home_") }) return rejected("\"$called\" היא כבר פקודה. צריך שם אחר.", "\"$called\" is already a command. Choose another name.")
        val steps = try { plans.read(what) } catch (e: BrainException) {
            return Preparation.Rejected(LocalizedText(texts.error(e.error, Language.HEBREW), texts.error(e.error, Language.ENGLISH)))
        }
        if (steps.isEmpty()) return rejected("לא הבנתי מה היכולת צריכה לעשות.", "I did not understand what the ability should do.")
        // The AI turns "tomorrow" into a date, which would be old the next time.
        steps.find { it.said.isEmpty() && DATED.containsMatchIn(it.id) }?.let { return rejected("תזכורות ואירועים אפשר לשמור ביכולת רק במילים פשוטות, למשל \"תזכיר לי בעוד שעה לשתות\".", "An ability can hold reminders and events only in simple words, such as \"remind me in an hour to drink\".") }
        return when (val ready = plans.prepare(steps)) {
            is Prepared.Problem -> Preparation.Rejected(ready.why)
            Prepared.Cancelled -> off
            is Prepared.Ready -> {
                val again = abilities.find(called) != null
                val list = ready.plan.list
                Preparation.Ready(
                    mapOf("name" to called, "steps" to PlannedSteps.write(steps)),
                    LocalizedText(
                        "כשאומרים \"$called\":\n${list.hebrew}\n" + if (again) "להחליף את היכולת הקיימת?" else "לשמור?",
                        "When you say \"$called\":\n${list.english}\n" + if (again) "Replace the ability you have?" else "Save this?",
                    ),
                )
            }
        }
    }

    private suspend fun one(arguments: Arguments, question: (Ability) -> LocalizedText?): Preparation {
        val found = abilities.find(arguments.text("name")) ?: return missing(arguments.text("name"))
        return Preparation.Ready(mapOf("name" to found.name), question(found))
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "ability_create", "יכולת חדשה", "Saves several commands under a name, when the user says: from now on, when I say X, do Y and Z", name,
            text("commands", "מה לעשות", "Everything it should do, in the user's own words, joined with 'and'"), unlock = true, confirm = true, prepare = ::prepareNew,
        ) { chosen ->
            abilities.save(chosen.text("name"), PlannedSteps.read(chosen.text("steps")))
            done("שמרתי. מעכשיו אומרים \"${chosen.text("name")}\".", "Saved. From now on say \"${chosen.text("name")}\".")
        },
        action(
            "ability_run", "הפעלת יכולת", "Runs an ability that the user saved", name, unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                val ability = abilities.find(arguments.text("name")) ?: return@prepare missing(arguments.text("name"))
                if (!settings.current().general) return@prepare off
                when (val ready = plans.prepare(ability.list)) {
                    is Prepared.Problem -> Preparation.Rejected(ready.why)
                    Prepared.Cancelled -> off
                    is Prepared.Ready -> Preparation.Ready(
                        mapOf("name" to ability.name, "agreed" to ready.plan.list.english), LocalizedText("${ready.plan.list.hebrew}\nלהתחיל?", "${ready.plan.list.english}\nStart?"),
                        harmless = !ready.plan.asks,
                    )
                }
            },
        ) { chosen ->
            val ability = abilities.find(chosen.text("name")) ?: return@action failed("היכולת כבר לא קיימת.", "The ability no longer exists.")
            when (val ready = plans.prepare(ability.list)) {
                is Prepared.Problem -> ActionResult.Failed(ready.why)
                Prepared.Cancelled -> failed("לא עשיתי כלום.", "I did nothing.")
                // The yes was for exactly this list.
                is Prepared.Ready -> if (ready.plan.asks && ready.plan.list.english != chosen.text("agreed")) failed("משהו השתנה בינתיים, אז לא עשיתי כלום.", "Something changed meanwhile, so I did nothing.") else plans.run(ready.plan)
            }
        },
        action("ability_open", "היכולות שלי", "Opens the abilities that the user made", unlock = true) { navigator.open("abilities"); done("אלה היכולות.", "Here are the abilities.") },
        action("ability_delete", "מחיקת יכולת", "Deletes an ability that the user made", name, unlock = true, confirm = true, prepare = { one(it) { found -> LocalizedText("למחוק את היכולת \"${found.name}\"?", "Delete the ability \"${found.name}\"?") } }) { chosen ->
            abilities.find(chosen.text("name"))?.let { abilities.delete(it.id) }
            done("מחקתי.", "Deleted.")
        },
        action("unable_open", "מה אני עוד לא יודע", "Opens the list of things that Ultron could not do", unlock = true) { navigator.open("unable"); done("זה מה שעוד לא הצלחתי.", "This is what I could not do yet.") },
        action(
            "cannot_do", "משהו שאי אפשר לעשות", "Call this when the user asked you to DO something on the phone and no function can do it, also not app_task. Never for questions",
            text("request", "הבקשה", "What the user asked for, in their words"), text("reason", "למה", "One short sentence in the user's language: why it is impossible"),
            text("closest", "מה כן", "One short sentence in the user's language that offers the closest thing that works. Leave out when there is none", required = false),
        ) { arguments ->
            val why = arguments.text("reason").take(300)
            unable.note(arguments.text("request"), LocalizedText(why, why))
            val said = listOfNotNull(why, arguments.textOrNull("closest")?.take(300)).joinToString(" ")
            ActionResult.Done(LocalizedText(said, said))
        },
    )

    private companion object { val DATED = Regex("^(?:reminder_set|alarm_set|calendar_)") }
}
