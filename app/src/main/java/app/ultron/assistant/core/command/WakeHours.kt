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
    /** "In seven hours" is counted from now, so it is never moved to a morning. */
    private val COUNTED = Regex(
        """\bin\s+(?:[\w.]+\s+){1,6}(?:hours?|hrs?|minutes?|mins?)\b|\bfrom now\b|(?<!\p{L})(?:בעוד|עוד)\s(?:\S+\s){0,4}(?:ו?שעה|ו?שעות|ו?שעתיים|ו?דקה|ו?דקות)(?!\p{L})""",
        RegexOption.IGNORE_CASE,
    )
    private const val CLOCK = 12
    private const val NAP = 6L
    private val WAKE = Regex("""\b(?:wake|awake|get up|get me up|i['’]?m up|im up|up by|out of bed|let me (?:over)?sleep)\b|לי לישון|תעיר|תעורר|להעיר|לקום|להתעורר|אקום|אתעורר|השכמה""", RegexOption.IGNORE_CASE)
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
        if (!repeats && COUNTED.containsMatchIn(said)) return found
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

    /**
     * "Actually at eight", after an alarm or a reminder for [last]: the same day and the same half of it, unless something else was said.
     * "To Sunday" keeps the hour.
     */
    fun near(text: String, last: LocalDateTime, now: LocalDateTime): LocalDateTime? {
        val said = listOf(text, text.replace(Regex("""^(?:at|to|for|on) """, RegexOption.IGNORE_CASE), ""), text.replace(Regex("""^[לב]-?(?=\S)"""), "")).distinct().firstNotNullOfOrNull { saidTime(it, now) } ?: return null
        if (said.onlyDay) return said.time.toLocalDate().atTime(last.toLocalTime()).takeIf { it > now }
        val otherDay = DAY.containsMatchIn(text)
        if (COUNTED.containsMatchIn(text)) return said.time.withSecond(0).withNano(0)
        val day = if (otherDay) said.time.toLocalDate() else last.toLocalDate()
        val hours = if (CERTAIN.containsMatchIn(text) || said.time.hour == 0 && !Regex("""12|twelve|שתים""").containsMatchIn(text) || Regex("""\b(?:1[3-9]|2[0-3])(?::|\b)""").containsMatchIn(text)) listOf(said.time.hour) else (said.time.hour % CLOCK).let { listOf(it, it + CLOCK) }
        val near = hours.map { day.atTime(it, said.time.minute) }.minBy { java.time.Duration.between(last.toLocalTime().atDate(day), it).abs() }
        return if (near > now) near else near.plusDays(1)
    }

    /** A day in the sentence. Without one, "move the meeting to 11" keeps the day of the meeting. */
    private val DAY = Regex("""\b(?:today|tonight|tomorrow|next|week|(?:sun|mon|tues|wednes|thurs|fri|satur)day|january|february|march|april|may|june|july|august|september|october|november|december)\b|\bin (?:a|an|\d+)\b|\d[/.-]\d|היום|הערב|הלילה|מחר|יום|שבוע|בעוד|עוד|(?:ינואר|פברואר|מרץ|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)""", RegexOption.IGNORE_CASE)

    private val DINNER = Regex("""\bdinner\b|ארוחת ערב""", RegexOption.IGNORE_CASE)

    private val TARGET = Regex("""(?:^|\s)(?:to\s|ל-?)""", RegexOption.IGNORE_CASE)

    /**
     * "Move my 7 am alarm to 8": "am" belongs to the old hour, and says that the new one is in the morning too. Without a day the alarm
     * keeps its own, so only the hour goes on: "08:00", or "~08:00" when the half of the day is still open. Then the alarm itself tells.
     */
    private fun alarm(found: Grammar.Match, text: String): Grammar.Match {
        val call = found.call
        val to = (call.arguments["to"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return found
        val from = (call.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val cut = TARGET.findAll(text).lastOrNull()?.range?.first ?: 0
        val named = DAY.containsMatchIn(text.substring(cut))
        val value = when {
            CERTAIN.containsMatchIn(text.substring(cut)) -> if (named) return found else hour(to.hour, to.minute)
            from != null && CERTAIN.containsMatchIn(text.substring(0, cut)) -> hour(to.hour % CLOCK + if (from.hour >= CLOCK) CLOCK else 0, to.minute).let { if (named) "${to.toLocalDate()}T$it" else it }
            named -> to.withHour(if (to.hour % CLOCK in 4..11) to.hour % CLOCK else to.hour).toString()
            else -> "~" + hour(to.hour % CLOCK, to.minute)
        }
        return found.with(call.copy(arguments = call.arguments + ("to" to value)))
    }

    private fun hour(hour: Int, minute: Int) = "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)

    /** Nobody has a meeting at five in the morning. */
    private fun one(found: Grammar.Match, text: String, now: LocalDateTime): Grammar.Match {
        val call = found.call
        if (call.id == "alarm_change") return alarm(found, text)
        val name = "time"
        val time = (call.arguments[name] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return found
        val said = listOf("event", "title").mapNotNull { call.arguments[it] as? String }.fold(text) { all, words -> all.replace(words, " ") }
        val certain = CERTAIN.containsMatchIn(said)
        val hour = time.hour % CLOCK
        val right = when {
            certain -> time.hour
            hour in 1..6 || DINNER.containsMatchIn(text) -> hour + CLOCK
            // The hour alone was said, so its half of the day only came from the clock now.
            call.id == "calendar_move" && !DAY.containsMatchIn(said) -> if (hour == 0) CLOCK else hour
            else -> time.hour
        }
        val fixed = time.withHour(right)
        val value = if (call.id == "calendar_move" && !DAY.containsMatchIn(said)) "%02d:%02d".format(java.util.Locale.ROOT, fixed.hour, fixed.minute) else fixed.toString()
        return if (value == call.arguments[name]) found else found.with(call.copy(arguments = call.arguments + (name to value)))
    }
}
