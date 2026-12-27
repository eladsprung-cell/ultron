package app.ultron.assistant.core.command

import java.time.LocalDateTime

/**
 * "At 7" is the next 7 that a clock shows. That is right for once, and wrong for "wake me every day at 7" when it is said in the
 * afternoon: it would ring at 19:00 every day. So what repeats, and an alarm for another day, does not depend on when it was said.
 */
internal object WakeHours {
    /** The part of the day was said, or an hour that only one part of the day has. */
    private val CERTAIN = Regex(
        """\b(?:am|pm|a\.m|p\.m|morning|noon|midday|afternoon|evening|night|tonight|midnight)\b|\d\s*(?:am|pm)\b|(?<![:\d])(?:1[3-9]|2[0-3]|0\d)\b|בוקר|צהר|ערב|לילה|חצות|אחה|אחרי ה|לפנות""",
        RegexOption.IGNORE_CASE,
    )
    private const val CLOCK = 12
    private const val NAP = 6L
    private val WAKE = Regex("""\b(?:wake|awake|get up)\b|תעיר|תעורר|להעיר|לקום|להתעורר|אקום|אתעורר""", RegexOption.IGNORE_CASE)
    /** "Every evening" is read as "every day", so its half of the day is still open. */
    private val EACH = Regex("""\b(?:every|each)\s+(morning|evening|night)\b|כל\s+(בוקר|ערב|לילה)""", RegexOption.IGNORE_CASE)

    fun fix(found: Grammar.Match, text: String, now: LocalDateTime): Grammar.Match {
        val call = found.call
        if (call.id == "calendar_move" || call.id == "calendar_add" || call.id == "alarm_change") return one(found, text, now)
        val alarm = call.id == "alarm_set"
        if (!alarm && call.id != "reminder_set") return found
        // The words of a reminder say nothing about its hour: "remind me every day at 8 to say good night".
        val said = (call.arguments["text"] as? String)?.let { text.replace(it, " ") } ?: text
        if (!alarm && call.arguments["time"] == null && (call.arguments["days"] as? String).orEmpty().isNotEmpty()) {
            // "Remind me every Sunday to take out the trash": in the morning, unless another part of the day was said.
            val hour = when (EACH.find(said)?.let { it.groupValues[1] + it.groupValues[2] }?.lowercase()) { "morning", "בוקר" -> 8; "evening", "ערב" -> 19; "night", "לילה" -> 21; else -> 9 }
            return found.with(call.copy(arguments = call.arguments + ("time" to now.toLocalDate().atTime(hour, 0).let { if (it <= now) it.plusDays(1) else it }.toString())))
        }
        val time = (call.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return found
        val repeats = (call.arguments["days"] as? String).orEmpty().isNotEmpty()
        // The next hour on the clock is never more than twelve hours away, so this is another day that was named.
        // Being woken is for a nap of a few hours, or for the next morning: "wake me at 6:30", said at ten in the morning.
        val otherDay = time > now.plusHours(if (alarm && WAKE.containsMatchIn(said)) NAP else CLOCK.toLong())
        val each = EACH.find(said)?.let { it.groupValues[1] + it.groupValues[2] }?.lowercase().takeIf { repeats }
        if (each == null && CERTAIN.containsMatchIn(said) || !repeats && !(alarm && otherDay)) return found
        val hour = time.hour % CLOCK
        val right = when {
            // "Every evening at 19:00" says the hour itself.
            each != null && CERTAIN.containsMatchIn(EACH.replace(said, " ")) -> return found
            each == "morning" || each == "בוקר" -> hour
            each == "evening" || each == "ערב" -> hour + CLOCK
            each != null -> if (hour < 5) hour else hour + CLOCK
            alarm -> if (hour in 4..11) hour else return found
            hour in 1..6 -> hour + CLOCK
            hour == 0 -> CLOCK
            else -> hour
        }
        val fixed = time.withHour(right).let { if (it <= now) it.plusDays(1) else it }
        return found.with(call.copy(arguments = call.arguments + ("time" to fixed.toString())))
    }

    /** The answer to "for what time?": "seven" is the next morning, unless that is only a nap away. */
    fun answer(time: LocalDateTime, said: String, now: LocalDateTime): LocalDateTime {
        if (CERTAIN.containsMatchIn(said) || time <= now.plusHours(NAP) || time.hour % CLOCK !in 4..11) return time
        return time.withHour(time.hour % CLOCK).let { if (it <= now) it.plusDays(1) else it }
    }

    /** A day in the sentence. Without one, "move the meeting to 11" keeps the day of the meeting. */
    private val DAY = Regex("""\b(?:today|tonight|tomorrow|next|week|(?:sun|mon|tues|wednes|thurs|fri|satur)day|january|february|march|april|may|june|july|august|september|october|november|december)\b|\bin (?:a|an|\d+)\b|\d[/.-]\d|היום|הערב|הלילה|מחר|יום|שבוע|בעוד|עוד|(?:ינואר|פברואר|מרץ|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)""", RegexOption.IGNORE_CASE)

    private val DINNER = Regex("""\bdinner\b|ארוחת ערב""", RegexOption.IGNORE_CASE)

    /** Nobody has a meeting at five in the morning, or moves an alarm to the evening without saying so. */
    private fun one(found: Grammar.Match, text: String, now: LocalDateTime): Grammar.Match {
        val call = found.call
        val name = if (call.id == "alarm_change") "to" else "time"
        val time = (call.arguments[name] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return found
        val said = listOf("event", "title").mapNotNull { call.arguments[it] as? String }.fold(text) { all, words -> all.replace(words, " ") }
        val certain = CERTAIN.containsMatchIn(said)
        val hour = time.hour % CLOCK
        val right = when {
            certain -> time.hour
            call.id == "alarm_change" -> if (hour in 4..11) hour else time.hour
            hour in 1..6 || DINNER.containsMatchIn(text) -> hour + CLOCK
            // The hour alone was said, so its half of the day only came from the clock now.
            call.id == "calendar_move" && !DAY.containsMatchIn(said) -> if (hour == 0) CLOCK else hour
            else -> time.hour
        }
        // "Move my alarm to 8", said at ten: eight in the morning is tomorrow.
        val fixed = time.withHour(right).let { if (call.id == "alarm_change" && it <= now) it.plusDays(1) else it }
        val value = if (call.id == "calendar_move" && !DAY.containsMatchIn(said)) "%02d:%02d".format(java.util.Locale.ROOT, fixed.hour, fixed.minute) else fixed.toString()
        return if (value == call.arguments[name]) found else found.with(call.copy(arguments = call.arguments + (name to value)))
    }
}
