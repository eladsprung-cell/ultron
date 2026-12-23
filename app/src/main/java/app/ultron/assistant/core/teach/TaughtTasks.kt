package app.ultron.assistant.core.teach

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the user taught. Shared by everyone on the phone, like routines. */
@Singleton
class TaughtTasks @Inject constructor(private val dao: TaughtDao, private val commands: CommandEngine, @param:MainScope private val scope: CoroutineScope) {
    /** Null until it was read for the first time. */
    val all = MutableStateFlow<List<TaughtTask>?>(null)
    private var started = false

    /** Lets a sentence reach a task by its name. */
    @Synchronized fun begin() {
        if (started) return
        started = true
        commands.taught = { text -> call(text, all.value.orEmpty().filter { it.approved }) }
        scope.launch { dao.all().collect { all.value = it } }
    }

    suspend fun now(): List<TaughtTask> { begin(); return all.first { it != null }.orEmpty() }
    suspend fun find(id: Long) = dao.find(id)
    suspend fun find(name: String) = dao.allNow().let { tasks -> tasks.filter { it.name.equals(name.trim(), true) }.ifEmpty { NameMatcher.find(name, tasks) { listOf(it.name) } } }
    suspend fun save(task: TaughtTask): Long = if (task.id == 0L) dao.add(task) else task.id.also { dao.update(task) }
    suspend fun delete(id: Long) = dao.delete(id)

    companion object {
        private val START = Regex("""^(?:(?:please|do|run|start|play|בבקשה|תעשה|תעשי|תריץ|תריצי|הרץ|הפעל|תפעיל|תפעילי)\s+(?:את\s+)?)+""", RegexOption.IGNORE_CASE)
        private val JOIN = Regex("""^(?:(?:to|for|with|in|at|on|של|אל|עם|את)\s+|ל(?=[א-תA-Za-z])|-)""", RegexOption.IGNORE_CASE)
        private fun plain(text: String) = text.lowercase().replace(Regex("""[.,!?"'׳״]"""), "").replace(Regex("\\s+"), " ").trim()

        /** Which of [names] the user said, also as "do my name". */
        fun named(text: String, names: List<String>): String? {
            val whole = text.trim().trimEnd('.', '!', '?')
            val said = listOf(whole, whole.replace(START, "")).map(::plain)
            return names.firstOrNull { plain(it).ifEmpty { null } in said }
        }

        /** The command that already does this. It breaks less than touching buttons. */
        fun shortcut(steps: List<TaughtStep>): LocalizedText? {
            val apps = steps.map { it.app }.filter { it.isNotEmpty() }.distinct()
            val typed = steps.any { it.kind == StepKind.TYPE }
            fun say(hebrew: String, english: String) = LocalizedText("יש כבר פקודה שעושה את זה, והיא יציבה יותר: \"$hebrew\".", "A command for this already exists, and it breaks less: \"$english\".")
            return when {
                steps.isNotEmpty() && steps.all { it.kind == StepKind.OPEN } -> say("תפתח את האפליקציה", "open the app")
                !typed || apps.size != 1 -> null
                apps[0] == "com.whatsapp" && steps.any { it.kind == StepKind.TAP && it.id == "send" } -> say("תשלח הודעה לדני: אני בדרך", "send a message to Dani: on my way")
                apps[0] == "com.google.android.youtube" -> say("תחפש ביוטיוב פסטה", "search YouTube for pasta")
                apps[0] == "com.google.android.apps.maps" || apps[0] == "com.waze" -> say("תנווט לתל אביב", "navigate to Tel Aviv")
                else -> null
            }
        }

        /** "Do my thing", or "send my location to Yossi" for a task called "send my location" with one part that changes. */
        fun call(text: String, tasks: List<TaughtTask>): ActionCall? {
            val whole = text.trim().trimEnd('.', '!', '?')
            for (said in listOf(whole, whole.replace(START, "")).distinct()) {
                for (task in tasks.sortedByDescending { it.name.length }) {
                    val name = plain(task.name).ifEmpty { continue }
                    if (plain(said) == name) return ActionCall("taught_run", mapOf("name" to task.name)).also { it.said = text }
                    if (task.parts.size == 1 && plain(said).startsWith("$name ")) {
                        val words = task.name.trim().split(Regex("\\s+")).size
                        val rest = said.trim().split(Regex("\\s+")).drop(words).joinToString(" ").replace(JOIN, "").trim()
                        if (rest.isNotEmpty() && rest.length < 60) return ActionCall("taught_run", mapOf("name" to task.name, "part" to rest)).also { it.said = text }
                    }
                }
            }
            return null
        }
    }
}
