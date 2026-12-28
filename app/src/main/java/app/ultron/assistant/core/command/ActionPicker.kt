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
        engine.wordsOf.forEach { (action, words) -> words.forEach { found.getOrPut(it) { mutableSetOf() } += action } }
        registry.definitions.forEach { action ->
            (words(action.description.english) + words(action.description.hebrew)).forEach { found.getOrPut(it) { mutableSetOf() } += action.id }
        }
        found
    }

    /** With [most] a part of a longer request gets its own share, so that its words do not compete with the other parts. */
    fun pick(messages: List<String>, most: Int = MOST): List<ActionDefinition> {
        // Only the user's own sentence can teach words. The AI may have read a message or a screen.
        val all = registry.definitions.filter { it.id != "shortcut_create" && it.id != "if_then_create" && it.id != "later_add" && it.id != "message_schedule" && it.id != "promise_remind" && it.id != "robot_amount" && it.id !in KNOWN_ANYWAY }
        val scores = HashMap<String, Double>()
        messages.flatMap(::words).flatMap { listOf(it, it.removeSuffix("s")) }.filter { it.length > 1 }.toSet().forEach { word ->
            // A word that fits few actions says more than "the" or "on".
            val fitting = actionsByWord[word] ?: return@forEach
            val weight = ln(1.0 + all.size.toDouble() / fitting.size)
            fitting.forEach { scores.merge(it, weight, Double::plus) }
        }
        val best = scores.entries.sortedByDescending { it.value }.take(most).map { it.key }.toSet()
        return all.filter { it.id in best || it.id in ALWAYS }
    }

    private companion object {
        const val MOST = 20
        /** Answers for when nobody can be asked. The AI knows all of this itself, and each one would use up part of the free limit. */
        val KNOWN_ANYWAY = setOf("know_about", "letter_next", "price_compare", "price_total", "change_due", "savings_plan", "fuel_need", "time_sum", "season_left", "country_compare", "shape_area", "card_pick", "food_calories", "city_distance", "sleep_times", "pace_speed", "distance_time", "cooking_weight", "percent_change", "chinese_year", "friday_13", "work_days", "country_fact", "capital_of", "general_fact", "element_fact", "month_days", "leap_year", "year_day", "time_here", "age_from_year", "star_sign", "number_write", "emergency_numbers", "joke_tell", "fun_fact", "riddle_tell", "riddle_answer", "kind_word", "small_talk", "hand_game", "random_letter", "year_left", "time_from_now", "time_left", "time_between", "time_difference", "age_exact", "date_part", "average_of", "prime_check", "factorial_of", "fraction_of", "percent_is", "word_play", "opposite_of", "animal_sound", "fun_pick", "color_pick", "team_split", "country_list", "count_aloud", "alphabet_say", "vat", "number_compare", "days_since", "number_work")
        val ALWAYS = setOf("open_app", "timer_start", "alarm_set", "reminder_set", "list_add", "list_read", "memory_remember", "memory_list", "app_task", "cannot_do", "message_send", "call_contact", "did_you_mean",
            // Often asked for with words that name nothing: "I am in the mood for some Queen", "this screen burns my eyes".
            "music_search", "volume_up", "volume_down", "brightness_up", "brightness_down", "do_not_disturb")
    }
}
