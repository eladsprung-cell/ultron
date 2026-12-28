package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/** How people really talk: they begin again, say "um", and change their mind in the middle. */
internal object Spoken {
    private val CHANGE = Regex("""[\s,.]+(?:no wait|wait no|no sorry|oh sorry|i mean|make that|make it|no|sorry|wait|actually|לא סליחה|לא רגע|רגע לא|אני מתכוון|אני מתכוונת|התכוונתי|כלומר|סליחה|בעצם|לא|רגע)[\s,.]+""", RegexOption.IGNORE_CASE)
    private val FILLER = Regex("""(?<![\p{L}\d])(?:u+m+|u+h+|e+r+m*|hmm+|אה+|אמ+|אממ+|אהמ+|יעני|כאילו)(?![\p{L}\d])[\s,.]*""", RegexOption.IGNORE_CASE)
    private val AGAIN = Regex("""(?<![\p{L}\d])(\p{L}+(?: \p{L}+){0,2})(?:[\s,]+\1)+(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val ALSO = Regex("""^(?:and also|and|also|but|ו(?=(?:מה|מי|כמה|מתי|איפה|איך|איזה|איזו|אל|ת\p{L}{3,})(?!\p{L})))\s*""", RegexOption.IGNORE_CASE)
    /** The recognizer writes other words that sound the same. A clock that is a fan does not exist. */
    private val CLOCK = Regex("""(שעון|השעון) (ה?)(?:מאורר|מורר|מעורער|מעוור|מתעורר|מעוררת|מאוררת|מערער)(?!\p{L})""")

    /** Only what can be changed without harm, and where a wrong guess is heard at once. Never the words of a message. A call and an event are asked about anyway. */
    private val CAN_CHANGE = setOf("alarm_set", "alarm_cancel", "timer_start", "timer_add", "reminder_set", "volume_set", "brightness_set", "home_temperature", "weather", "calendar_add", "call_contact", "open_app")

    fun heard(text: String) = text.replace(CLOCK, "$1 $2מעורר").replace(LIKE, "$1 ")
    /** "In like ten minutes", "בעוד איזה עשר דקות". */
    private val LIKE = Regex("""\b(in|for|at|around) (?:like|about|maybe|around|say) (?=(?:\d|a |an |half|one|two|three|four|five|six|seven|eight|nine|ten|twenty|thirty|fifteen))""", RegexOption.IGNORE_CASE)

    /** "Wake me at seven, no, at eight": the last words are said again, and only one thing may change by that. */
    fun corrected(text: String, parse: (String) -> ActionCall?): ActionCall? {
        for (change in CHANGE.findAll(text)) {
            val before = text.substring(0, change.range.first).trim().split(' ').filter { it.isNotEmpty() }
            val after = text.substring(change.range.last + 1).trim()
            if (before.size < 2 || after.isEmpty() || after.count { it == ' ' } > MOST_AFTER) continue
            val first = parse(before.joinToString(" "))
            if (first != null && (first.id !in CAN_CHANGE || first.id == "reminder_set" && "time" !in first.arguments)) continue
            for (count in 1..minOf(MOST_BEFORE, before.size - 1)) {
                val new = parse((before.dropLast(count) + after).joinToString(" ")) ?: continue
                if (new.id !in CAN_CHANGE) continue
                if (first == null) { if (new.id != "reminder_set" && "name" !in new.arguments) return new else continue }
                val changed = (new.arguments.keys + first.arguments.keys).filter { new.arguments[it] != first.arguments[it] }
                // "Remind me at five, sorry, at six to call Mom": what to do is said only after the change.
                val whatLater = new.id == "reminder_set" && (first.arguments["text"]?.toString()?.lowercase() ?: "") in setOf("", "תזכורת", "reminder") && changed.toSet() == setOf("time", "text")
                if (new.id == first.id && whatLater) return new
                if (new.id == first.id && new.arguments.keys == first.arguments.keys && changed.size == 1 && changed[0] !in setOf("text", "name", "title")) return new
            }
        }
        return null
    }

    /** "Turn on turn on the flashlight". Null when it does not begin with the same words twice. */
    fun begunTwice(text: String): String? = AGAIN.matchAt(text.trimStart(), 0)?.let { text.trimStart().replaceRange(it.range, it.groupValues[1]) }

    /** Without "um", without the "and" that some begin with, and without words that were said twice. Null when there is nothing of that. */
    fun cleaned(text: String): String? = text.replace(FILLER, "").replace(AGAIN, "$1").trim().replace(ALSO, "").takeIf { it != text.trim() && it.isNotEmpty() }

    private const val MOST_BEFORE = 5
    private const val MOST_AFTER = 5
}
