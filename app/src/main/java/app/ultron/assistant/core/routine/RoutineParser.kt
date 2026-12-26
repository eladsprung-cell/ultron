package app.ultron.assistant.core.routine

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.tokenize

/** Finds "every morning at 7 turn on the flashlight and read the news": a moment, and then ordinary commands. */
object RoutineParser {
    private val START = Regex("""^(every|each|when|whenever|if|at|כל|כש|כאשר|מתי|אם|ב)""")
    /** These have repeating days of their own. "Remind me every day" is a reminder and not a routine. */
    private val OWN_DAYS = setOf("alarm_set", "reminder_set", "calendar_add", "timer_start")

    /** "At 7 turn on the flashlight" is a command for once. In a routine the time belongs to its beginning. */
    private val ONCE = setOf("later_add", "message_schedule")

    private val ASKED = Regex("""^(?:(?:hey |ok |please |ultron,? |אולטרון,? |בבקשה )*)((?:remind me|(?:תזכיר|תזכירי|הזכר|הזכירי) לי)) (.+?)[.!]?$""", RegexOption.IGNORE_CASE)
    private val SOON = Regex("""\b(?:as soon as|the next time|next time|once)(?= i )""", RegexOption.IGNORE_CASE)

    /** "Remind me to call mom when I get home" and "remind me when I get home to call mom": the moment is not a time but something that happens. */
    private fun reminder(text: String): ActionCall? {
        val (asked, said) = ASKED.find(text.trim())?.destructured ?: return null
        val what = SOON.replace(said, "when")
        val tokens = tokenize(what)
        fun begins(word: String) = word in setOf("when", "whenever", "every", "each") || word.startsWith("כש") || word == "כאשר" || word == "כל"
        fun moment(from: Int, to: Int) = Trigger.read(tokens.subList(from, to).map { it.word })?.takeIf { it.kind != TriggerKind.TIME }
        fun made(moment: String, rest: String) = ActionCall("routine_create", mapOf("when" to moment.trim(' ', ','), "commands" to "$asked ${rest.trim(' ', ',')}")).also { it.said = text }
        if (tokens.isNotEmpty() && begins(tokens[0].word)) for (cut in 2 until tokens.size) {
            val rest = what.substring(tokens[cut].start)
            if ((rest.startsWith("to ", true) || rest.startsWith("that ", true) || rest.startsWith("about ", true) || rest.startsWith("ל")) && moment(0, cut) != null) return made(what.substring(0, tokens[cut - 1].end), rest)
        }
        for (cut in tokens.size - 2 downTo 1) if (begins(tokens[cut].word) && moment(cut, tokens.size) != null) return made(what.substring(tokens[cut].start), what.substring(0, tokens[cut - 1].end))
        return null
    }

    fun parse(text: String, read: (String) -> List<ActionCall>): ActionCall? {
        fun understand(part: String) = read(part).takeIf { calls -> calls.none { it.id in ONCE } }.orEmpty()
        reminder(text)?.let { return it }
        val tokens = tokenize(text)
        if (tokens.size < 3 || understand(text).singleOrNull()?.id in OWN_DAYS) return null
        fun words(from: Int, to: Int) = tokens.subList(from, to).map { it.word }
        fun routine(moment: String, commands: String) = ActionCall("routine_create", mapOf("when" to moment.trim(' ', ',', '.'), "commands" to commands.trim(' ', ',', '.'))).also { it.said = text }
        if (START.containsMatchIn(tokens[0].word)) {
            // The shortest moment that leaves a real command behind it.
            for (cut in 1 until tokens.size) {
                Trigger.read(words(0, cut)) ?: continue
                val rest = text.substring(tokens[cut].start)
                if (understand(rest).isNotEmpty()) return routine(text.substring(0, tokens[cut - 1].end), rest)
            }
        }
        // "Turn off the lights every day at 23:00"
        for (cut in tokens.size - 2 downTo 1) {
            if (tokens[cut].word !in setOf("every", "when", "whenever", "כל") && !tokens[cut].word.startsWith("כש")) continue
            Trigger.read(words(cut, tokens.size)) ?: continue
            val front = text.substring(0, tokens[cut - 1].end)
            val calls = understand(front)
            if (calls.isNotEmpty() && calls.none { it.id in OWN_DAYS }) return routine(text.substring(tokens[cut].start), front)
        }
        return null
    }
}
