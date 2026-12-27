package app.ultron.assistant.core.routine

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.command.tokenize
import java.time.LocalDateTime

/** A command for later: "in 10 minutes turn off the lights", "turn on the flashlight at 9 pm". */
data class SaidLater(val time: LocalDateTime, val command: String)

object LaterParser {
    /** These have a time of their own. */
    private val TIMED = Regex("^(camera_shoot|timer_|alarm_|reminder_|calendar_|event|sleep_|music_stop_in|silence_|later_|if_then_|routine_|date_|birthday_|countdown|day_|birthday|memory_|jewish_|bus|ride|transit)")
    /** The end of a free text belongs to the text: "write to Dani that I am coming at 8". */
    private val OPEN = setOf("text", "message", "query", "item", "what", "topic", "rule", "song", "saying", "word")
    private val STARTS = Regex("^(?:(?:in|at|on|tomorrow|tonight|today|this|next|after|midnight|noon)\\b|ב|מחר|היום|הלילה|הערב|עוד|אחרי)", RegexOption.IGNORE_CASE)
    private val TIED = Regex("^(?:[,:]? *(?:then |please |and |אז |בבקשה )?)", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""\d|minute|hour|second|noon|midnight|o'?clock|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|half|quarter|דק|שע|שני|חצות|צהריים|אחת|שתיים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|חצי|רבע""", RegexOption.IGNORE_CASE)

    /** An exact time that is still ahead, or null. "Today" alone says no hour, and "at home" is no time. */
    internal fun time(part: String, now: LocalDateTime): LocalDateTime? {
        val clean = part.trim(' ', ',')
        if (NO_CLOCK.containsMatchIn(clean)) return null
        if (!STARTS.containsMatchIn(clean) || !CLOCK.containsMatchIn(clean)) return null
        return saidTime(clean, now)?.takeIf { !it.onlyDay && it.time > now }?.time
    }

    /** "Set the volume at half", "tap on the last one". */
    private val NO_CLOCK = Regex("^(?:at|on|in) (?:a )?(?:half|(?:(?:the|this|that)(?: \\w+)?|last|next|other|\\w+(?:st|nd|rd|th)) one)$", RegexOption.IGNORE_CASE)

    fun isTimed(id: String) = TIMED.containsMatchIn(id) || id == "time_from_now"

    fun read(said: String, now: LocalDateTime, understand: (String) -> List<ActionCall>): SaidLater? {
        val text = said.trim().trimEnd('.', '!')
        val words = tokenize(text)
        if (words.size !in 3..40) return null
        fun time(part: String) = time(part, now)
        if (STARTS.containsMatchIn(text)) for (cut in minOf(words.size - 1, MOST_TIME) downTo 1) {
            val time = time(text.substring(0, words[cut - 1].end)) ?: continue
            val command = TIED.replace(text.substring(words[cut].start), "").trim()
            val calls = understand(command)
            if (calls.isNotEmpty() && calls.none { TIMED.containsMatchIn(it.id) }) return SaidLater(time, command)
        }
        for (cut in maxOf(1, words.size - MOST_TIME) until words.size) {
            val time = time(text.substring(words[cut].start)) ?: continue
            val command = text.substring(0, words[cut - 1].end).trim(' ', ',')
            val calls = understand(command)
            if (calls.isNotEmpty() && calls.none { call -> TIMED.containsMatchIn(call.id) || call.arguments.keys.any { it in OPEN } }) return SaidLater(time, command)
        }
        return null
    }

    private const val MOST_TIME = 7
}
