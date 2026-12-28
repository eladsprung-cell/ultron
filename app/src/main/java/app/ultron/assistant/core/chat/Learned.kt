package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.memory.MemoryRepository
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sentences that the phone did not understand and Gemini did. After Gemini understood the same sentence in the same way
 * twice, the phone does it by itself: at once, and without internet. Kept per person, in the settings.
 *
 * Only for small things that need no yes. Nothing that sends, calls, costs, deletes, writes or has a date is learned, and
 * only words the user said or typed to Ultron come in here.
 */
object Learned {
    data class Wording(val text: String, val call: ActionCall, val times: Int) { val known get() = times >= ENOUGH }

    private const val ENOUGH = 2
    private const val MOST = 200

    private val HARMLESS = listOf(
        "flashlight_on", "flashlight_off", "volume_", "brightness_", "music_", "ringer_mode", "do_not_disturb", "open_app", "open_settings", "open_screen", "open_camera", "go_home",
        "recent_apps", "lock_phone", "home_power", "home_brightness", "home_color", "home_temperature", "home_mode", "home_scene", "home_status", "timer_start", "timer_status", "stopwatch_",
        "weather", "battery_", "current_", "storage_status", "connection_status", "briefing", "news", "messages_missed", "calendar_next", "alarm_list", "next_alarm", "reminder_list", "list_read",
        "bus_next", "sun_times", "find_phone", "game_start", "games_open", "joke_tell", "fun_fact", "riddle_tell", "small_talk", "kind_word", "capabilities",
    )
    /** "Do that again" and "and in the kitchen" mean something else every time. */
    private val DEPENDS = Regex(
        "^(?:and|also|but|no|yes|then|so|ok|okay|or|גם|וגם|אבל|לא|כן|אז|או|אוקיי|בסדר)(?!\\p{L})|(?<!\\p{L})(?:again|same|instead|another|other|them|those|previous|last|before|שוב|אותו|אותה|אותם|אותן|במקום|הקודם|הקודמת|האחרון|האחרונה|ההוא|ההיא|אחר|אחרת)(?!\\p{L})|" +
            "(?<!\\p{L})(?:turn|make|do|play|open|put|set|change|start|try|use) (?:it|that|this)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    private val DATE = Regex("\\d{4}-\\d{2}")
    private val MARKS = Regex("[.,!?\"״]")
    private val SPACES = Regex("\\s+")
    private val WRONG = Regex(
        "(?:no,? )?(?:that(?:[’']?s| is|[’']?s was| was) (?:wrong|not what i (?:meant|said|asked|wanted))|not what i meant|i didn[’']?t mean that|wrong)|" +
            "(?:לא,? )?(?:לא לזה התכוונתי|לא התכוונתי לזה|לא זה מה שרציתי|לא זה מה שביקשתי|טעית|טעות|לא נכון)",
        RegexOption.IGNORE_CASE,
    )

    fun plain(text: String) = text.replace(MARKS, "").replace(SPACES, " ").trim().lowercase()

    fun isWrong(text: String) = WRONG.matches(text.trim().trimEnd('.', '!'))

    fun find(all: List<Wording>, text: String): ActionCall? = plain(text).let { said -> all.find { it.known && it.text == said } }?.call?.let { ActionCall(it.id, it.arguments).also { call -> call.said = text } }

    fun mayLearn(text: String, call: ActionCall, needsYes: Boolean): Boolean {
        val said = plain(text)
        return !needsYes && HARMLESS.any { if (it.endsWith("_")) call.id.startsWith(it) else call.id == it } && said.length in 4..80 && ' ' in said &&
            !DEPENDS.containsMatchIn(said) && !MemoryRepository.looksSecret(text) &&
            call.arguments.values.all { it is Boolean || it is Number || it is String && it.length < 60 && !DATE.containsMatchIn(it) }
    }

    /** Gemini did [call] for [text]. When it once did something else for the same words, the count starts again. */
    fun add(all: List<Wording>, text: String, call: ActionCall): List<Wording> {
        val said = plain(text)
        val old = all.find { it.text == said }
        val same = old != null && old.call.id == call.id && old.call.arguments.mapValues { "${(it.value as? Number)?.toDouble() ?: it.value}" } == call.arguments.mapValues { "${(it.value as? Number)?.toDouble() ?: it.value}" }
        return (all.filter { it.text != said } + Wording(said, call, if (same) old.times + 1 else 1)).takeLast(MOST)
    }

    fun forget(all: List<Wording>, text: String) = plain(text).let { said -> all.filter { it.text != said } }

    fun write(all: List<Wording>): String = JSONArray(all.map { JSONObject().put("text", it.text).put("id", it.call.id).put("with", JSONObject(it.call.arguments)).put("times", it.times) }).toString()

    fun read(saved: String): List<Wording> = if (saved.isEmpty()) emptyList() else runCatching {
        JSONArray(saved).let { all ->
            (0 until all.length()).map { all.getJSONObject(it) }.map { one ->
                val with = one.getJSONObject("with")
                Wording(one.getString("text"), ActionCall(one.getString("id"), with.keys().asSequence().associateWith { with.get(it) }), one.getInt("times"))
            }
        }
    }.getOrDefault(emptyList())
}
