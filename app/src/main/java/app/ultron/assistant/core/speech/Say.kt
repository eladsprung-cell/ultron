package app.ultron.assistant.core.speech

import app.ultron.assistant.core.action.LocalizedText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** Turns durations and times into natural words, for answers that are also read aloud. */
object Say {
    /** "Every hour", "every 2 hours". */
    /** Below 0 it counts months: see Scheduled.seconds. */
    fun every(seconds: Long): LocalizedText = if (seconds < 0) when (seconds) {
        -1L -> LocalizedText("כל חודש", "every month"); -2L -> LocalizedText("כל חודשיים", "every two months"); -12L -> LocalizedText("כל שנה", "every year")
        else -> LocalizedText("כל ${-seconds} חודשים", "every ${-seconds} months")
    } else if (seconds >= 86_400) when (val days = seconds / 86_400) {
        1L -> LocalizedText("כל יום", "every day"); 2L -> LocalizedText("כל יומיים", "every two days")
        7L -> LocalizedText("כל שבוע", "every week"); 14L -> LocalizedText("כל שבועיים", "every two weeks")
        else -> if (days % 7 == 0L) LocalizedText("כל ${days / 7} שבועות", "every ${days / 7} weeks") else LocalizedText("כל $days ימים", "every $days days")
    } else duration(seconds).let { LocalizedText("כל ${it.hebrew}", "every " + it.english.removePrefix("1 ")) }

    fun duration(seconds: Long): LocalizedText {
        val hours = seconds / 3_600
        val minutes = seconds % 3_600 / 60
        val rest = seconds % 60
        val hebrew = listOfNotNull(
            when (hours) { 0L -> null; 1L -> "שעה"; 2L -> "שעתיים"; else -> "$hours שעות" },
            when (minutes) { 0L -> null; 1L -> "דקה"; 2L -> "שתי דקות"; else -> "$minutes דקות" },
            when (rest) { 0L -> null; 1L -> "שנייה"; 2L -> "שתי שניות"; else -> "$rest שניות" },
        )
        fun unit(count: Long, name: String) = if (count == 0L) null else "$count $name" + if (count == 1L) "" else "s"
        val english = listOfNotNull(unit(hours, "hour"), unit(minutes, "minute"), unit(rest, "second"))
        // Hebrew writes "and" before digits with a hyphen: "שעה ו-10 דקות".
        val joined = hebrew.dropLast(1).joinToString(", ") +
            if (hebrew.size > 1) " ו" + (if (hebrew.last()[0].isDigit()) "-" else "") + hebrew.last() else hebrew.lastOrNull() ?: "0 שניות"
        return LocalizedText(joined, english.joinToString(" and ").ifEmpty { "0 seconds" })
    }

    private val clock = DateTimeFormatter.ofPattern("H:mm")

    fun time(time: LocalDateTime): String = time.format(clock)

    /** "tomorrow at 7:00", "ביום שלישי ב-7:00". */
    fun moment(time: LocalDateTime, today: LocalDate): LocalizedText {
        val at = time(time)
        return when (time.toLocalDate().toEpochDay() - today.toEpochDay()) {
            0L -> LocalizedText("היום ב-$at", "today at $at")
            1L -> LocalizedText("מחר ב-$at", "tomorrow at $at")
            in 2L..6L -> LocalizedText("ב${day(time.dayOfWeek).hebrew} ב-$at", "on ${day(time.dayOfWeek).english} at $at")
            else -> date(time.toLocalDate()).let { LocalizedText("ב-${it.hebrew} ב-$at", "on ${it.english} at $at") }
        }
    }

    fun day(day: DayOfWeek) = LocalizedText(
        day.getDisplayName(TextStyle.FULL, Language.HEBREW.locale), day.getDisplayName(TextStyle.FULL, Language.ENGLISH.locale),
    )

    fun date(date: LocalDate) = LocalizedText(
        date.format(DateTimeFormatter.ofPattern("d בMMMM", Language.HEBREW.locale)),
        date.format(DateTimeFormatter.ofPattern("MMMM d", Language.ENGLISH.locale)),
    )

    fun days(days: Set<DayOfWeek>): LocalizedText = when {
        days.size == 7 -> LocalizedText("כל יום", "every day")
        else -> days.sortedBy { it.value % 7 }.map(::day).let { names ->
            LocalizedText("כל " + names.joinToString(", ") { it.hebrew }, "every " + names.joinToString(", ") { it.english })
        }
    }

    fun list(items: List<String>, language: Language): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + (if (language == Language.HEBREW) " ו" + (if (items.last()[0] in 'א'..'ת') "" else "-") else " and ") + items.last()
    }
}
