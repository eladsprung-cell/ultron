package app.ultron.assistant.core.general

import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.PendingAction
import app.ultron.assistant.core.action.Preview
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.ActionPicker
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.speech.Language
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** One action of the registry with its values. [said] is what the user said for it, or empty when the AI chose it. */
data class PlannedStep(val id: String, val arguments: Map<String, Any> = emptyMap(), val said: String = "")

object PlannedSteps {
    const val MOST = 10
    fun write(steps: List<PlannedStep>): String = JSONArray(steps.map { JSONObject().put("id", it.id).put("said", it.said).put("values", JSONObject(it.arguments)) }).toString()

    /** Empty when the text is damaged. The registry checks every value again before it runs. */
    fun read(text: String): List<PlannedStep> = runCatching {
        val all = JSONArray(text)
        List(minOf(all.length(), MOST)) { all.getJSONObject(it) }.map { one ->
            val values = one.getJSONObject("values")
            PlannedStep(one.getString("id"), values.keys().asSequence().associateWith { values.get(it) }, one.optString("said"))
        }
    }.getOrDefault(emptyList())
}

/** Every step was looked at, and nothing was done yet. */
class ReadyPlan internal constructor(internal val steps: List<ReadyStep>) {
    /** At least one step sends, calls, deletes or changes something that needs a yes. */
    val asks get() = steps.any { it.asks }
    val list = LocalizedText(numbered { it.hebrew }, numbered { it.english })
    private fun numbered(words: (LocalizedText) -> String) = steps.mapIndexed { i, step -> "${i + 1}. ${words(step.words)}" }.joinToString("\n")
}

internal class ReadyStep(val pending: PendingAction, val asks: Boolean, val words: LocalizedText)

sealed interface Prepared {
    data class Ready(val plan: ReadyPlan) : Prepared
    data class Problem(val why: LocalizedText) : Prepared
    data object Cancelled : Prepared
}

/**
 * Several actions for one request. All of them are prepared before the first one runs, so one question can name
 * everything that needs a yes. Each step still passes every check of the registry.
 */
@Singleton
class Plans @Inject constructor(
    private val registry: Lazy<ActionRegistry>,
    private val tasks: Lazy<AppTasks>,
    private val picker: Lazy<ActionPicker>,
    private val commands: CommandEngine,
    private val brain: Brain,
    private val texts: SpokenTexts,
) {
    fun allowed(id: String) = !NOT_IN_PLANS.containsMatchIn(id)

    /** The phone's own rules first, and the AI only when they do not understand all of it. Throws a BrainException. */
    suspend fun read(text: String): List<PlannedStep> {
        val calls = commands.think { parse(text) }
        if (calls.isNotEmpty()) return calls.map(::step)
        return if (brain.cloudReady && registry.get().isOnline()) think(text) else emptyList()
    }

    fun step(call: ActionCall) = PlannedStep(call.id, call.arguments, call.said)

    /** The AI chooses the actions, and nothing runs while it does. It sees only the user's words. */
    suspend fun think(text: String): List<PlannedStep> {
        val found = mutableListOf<PlannedStep>()
        val actions = commands.think { picker.get().pick(listOf(text)) }.filter { allowed(it.id) }
        val offered = actions.map { it.id }.toSet()
        brain.reply(BrainRequest(INSTRUCTIONS, listOf(BrainTurn(true, text)), actions, needsCloud = true)) { id, arguments ->
            if (id !in offered) "There is no such function."
            else if (found.size >= PlannedSteps.MOST) "Too many steps. Write OK."
            else { found += PlannedStep(id, arguments); "Noted as step ${found.size}. Nothing was done yet. Call the next function, or write OK when every part of the request is noted." }
        }.collect {}
        return found.distinct()
    }

    /** [choose] asks which one is meant, such as which Dani. It returns null for "none". */
    suspend fun prepare(steps: List<PlannedStep>, choose: (suspend (LocalizedText, List<LocalizedText>) -> Int?)? = null): Prepared {
        val ready = mutableListOf<ReadyStep>()
        for (saved in steps) {
            val fresh = freshen(saved)
            fun problem(why: LocalizedText) = Prepared.Problem(words(fresh).let { LocalizedText("${it.hebrew}: ${why.hebrew}", "${it.english}: ${why.english}") })
            if (!allowed(fresh.id)) return problem(NotHere)
            var step = fresh
            var seen = registry.get().preview(step.id, step.arguments)
            val tried = mutableSetOf(step.id)
            while (seen is Preview.Not && seen.result is ActionResult.NotUnderstood && step.said.isNotEmpty()) {
                // "Open the blinds" is no app, but it is a command for the home.
                val last = step
                val other = commands.think { other(ActionCall(last.id, last.arguments).also { it.said = last.said }, tried) } ?: break
                tried += other.id
                if (!allowed(other.id)) break
                step = step(other)
                seen = registry.get().preview(step.id, step.arguments)
            }
            when (val now = seen) {
                is Preview.Ready -> ready += ReadyStep(now.pending, now.asks, if (now.asks) now.pending.question else words(step))
                is Preview.Choose -> {
                    val options = now.pending.options
                    val picked = if (choose == null) return problem(Several) else choose(now.pending.question, options.map { it.label }) ?: return Prepared.Cancelled
                    val label = options[picked].label
                    val about = words(step)
                    ready += ReadyStep(registry.get().picked(now.pending, options[picked]), now.asks, LocalizedText("${about.hebrew} (${label.hebrew})", "${about.english} (${label.english})"))
                }
                is Preview.Not -> return problem(LocalizedText(texts.result(now.result, Language.HEBREW), texts.result(now.result, Language.ENGLISH)))
            }
        }
        return Prepared.Ready(ReadyPlan(ready))
    }

    /** "Remind me tomorrow" means another day each time, so the words are understood again. */
    private suspend fun freshen(step: PlannedStep): PlannedStep =
        if (step.said.isEmpty()) step else commands.think { parse(step.said) }.singleOrNull { it.id == step.id }?.let(::step) ?: step

    /** Call this only after the user agreed to [ReadyPlan.list], or when nothing in it [ReadyPlan.asks]. Stops at the first step that fails. */
    suspend fun run(plan: ReadyPlan): ActionResult {
        val said = mutableListOf<LocalizedText>()
        var private = false
        val work = tasks.get()
        work.quiet = true
        try {
            plan.steps.forEachIndexed { index, step ->
                var result = registry.get().confirm(step.pending)
                if (result is ActionResult.Done && work.state.value.running) {
                    // A task in another app goes on by itself. The next step has to wait for it.
                    val end = work.state.first { !it.running }
                    val words = end.result ?: LocalizedText("", "")
                    result = if (end.worked) ActionResult.Done(words) else ActionResult.Failed(words)
                }
                if (result !is ActionResult.Done) {
                    val why = LocalizedText(texts.result(result, Language.HEBREW), texts.result(result, Language.ENGLISH))
                    return ActionResult.Failed(stopped(plan, index, why))
                }
                private = private || result.isPrivate
                result.message?.takeIf { it.english.isNotBlank() }?.let { said += it }
            }
        } finally {
            work.quiet = false
        }
        val all = LocalizedText(said.joinToString("\n") { it.hebrew }, said.joinToString("\n") { it.english })
        return ActionResult.Done(if (said.isEmpty()) LocalizedText("סיימתי.", "Done.") else all, private)
    }

    private fun stopped(plan: ReadyPlan, at: Int, why: LocalizedText): LocalizedText {
        fun names(from: Int, to: Int, words: (LocalizedText) -> String) = plan.steps.subList(from, to).joinToString(", ") { words(it.words).trimEnd('?', '.') }
        val last = plan.steps.size
        val hebrew = "עצרתי בצעד ${at + 1}: ${plan.steps[at].words.hebrew.trimEnd('?', '.')}. ${why.hebrew}" + (if (at > 0) "\nבוצע: ${names(0, at) { it.hebrew }}." else "\nשום דבר לא בוצע.") + if (at + 1 < last) "\nלא בוצע: ${names(at + 1, last) { it.hebrew }}." else ""
        val english = "I stopped at step ${at + 1}: ${plan.steps[at].words.english.trimEnd('?', '.')}. ${why.english}" + (if (at > 0) "\nDone: ${names(0, at) { it.english }}." else "\nNothing was done.") + if (at + 1 < last) "\nNot done: ${names(at + 1, last) { it.english }}." else ""
        return LocalizedText(hebrew, english)
    }

    /** What a step does, in plain words. */
    fun words(step: PlannedStep): LocalizedText {
        if (step.said.isNotEmpty()) return LocalizedText(step.said, step.said)
        val about = registry.get().find(step.id)?.description ?: LocalizedText(step.id, step.id)
        if (step.id == "app_task") return LocalizedText("בתוך אפליקציה: ${step.arguments["task"]}", "In an app: ${step.arguments["task"]}")
        val values = step.arguments.values.filter { it !is Boolean }.joinToString(", ") { if (it is Double && it % 1 == 0.0) it.toLong().toString() else it.toString() }
        return if (values.isEmpty()) about else LocalizedText("${about.hebrew}: $values", "${about.english}: $values")
    }

    companion object {
        /** These need the user in front of them, change who uses the phone, or are plans themselves. */
        private val NOT_IN_PLANS = Regex("^(kids_|profile_|backup_|feedback|screen_tap$|screen_type$|numbers_|dictation_|send_text$|ability_|cannot_do$|unable_|shortcut_|not_meant$|teach_|task_stop$|game_)")
        private val NotHere = LocalizedText("את זה אי אפשר לשלב עם דברים אחרים.", "This cannot be combined with other things.")
        private val Several = LocalizedText("יש כמה אפשרויות. צריך להגיד את השם המלא.", "Several fit. Say the full name.")
        private val INSTRUCTIONS = """
            Split the user's request into steps by calling the functions, in the order in which they should happen.
            Nothing runs now: the user sees the list first and decides.
            Add no step that the user did not ask for. Copy the text of messages exactly.
            When something should happen later, at a time or a place, use the function that creates a routine or a reminder for it.
            Use app_task only for a part that no other function fits.
            If a part is impossible, leave it out and write which part it is.
        """.trimIndent()
    }
}
