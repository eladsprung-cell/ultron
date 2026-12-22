package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.ActionRegistry
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln

/**
 * Chooses which actions the cloud AI is told about. It works worse with very long lists, and each
 * one uses up part of the free limit, so only those that may fit the message are sent.
 */
@Singleton
class ActionPicker @Inject constructor(private val engine: CommandEngine, private val registry: ActionRegistry) {
    private val actionsByWord: Map<String, Set<String>> by lazy {
        val found = HashMap<String, MutableSet<String>>()
        val cache = WordCache()
        engine.phrases.forEach { phrase ->
            phrase.sentences.flatMapTo(HashSet()) { it.split(' ') }.filter { '{' !in it }.flatMap(cache::of).forEach { found.getOrPut(it) { mutableSetOf() } += phrase.action }
        }
        registry.definitions.forEach { action ->
            (words(action.description.english) + words(action.description.hebrew)).forEach { found.getOrPut(it) { mutableSetOf() } += action.id }
        }
        found
    }

    fun pick(messages: List<String>): List<ActionDefinition> {
        val all = registry.definitions
        val scores = HashMap<String, Double>()
        messages.flatMap(::words).toSet().forEach { word ->
            // A word that fits few actions says more than "the" or "on".
            val fitting = actionsByWord[word] ?: return@forEach
            val weight = ln(1.0 + all.size.toDouble() / fitting.size)
            fitting.forEach { scores.merge(it, weight, Double::plus) }
        }
        val best = scores.entries.sortedByDescending { it.value }.take(MOST).map { it.key }.toSet()
        return all.filter { it.id in best || it.id in ALWAYS }
    }

    private companion object {
        const val MOST = 20
        val ALWAYS = setOf("open_app", "timer_start", "alarm_set", "reminder_set", "list_add", "list_read", "memory_remember", "memory_list", "app_task")
    }
}
