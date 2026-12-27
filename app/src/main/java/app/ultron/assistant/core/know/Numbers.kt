package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** Ways to write a number. */
object WrittenNumbers {
    private val ROMAN = listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")
    /** Null outside 1 to 3999, where there is no usual way to write it. */
    /** 14 for "XIV". Null for what is not written the usual way, such as "IIII", or is no number at all. */
    fun fromRoman(text: String): Long? {
        val digits = text.trim().uppercase().map { mapOf('I' to 1L, 'V' to 5L, 'X' to 10L, 'L' to 50L, 'C' to 100L, 'D' to 500L, 'M' to 1000L)[it] ?: return null }
        if (digits.isEmpty()) return null
        val value = digits.indices.sumOf { i -> if (digits.drop(i + 1).firstOrNull()?.let { it > digits[i] } == true) -digits[i] else digits[i] }
        return value.takeIf { roman(it) == text.trim().uppercase() }
    }

    fun roman(number: Long): String? {
        if (number !in 1..3999) return null
        var left = number.toInt()
        return buildString { ROMAN.forEach { (value, letters) -> while (left >= value) { append(letters); left -= value } } }
    }
    fun binary(number: Long): String = number.toString(2)
}

/** Months and signs, by the calendar alone. */
object Calendars {
    fun month(name: String): Month? {
        val said = name.trim().trimEnd('?', '.').lowercase().removePrefix("חודש ")
        return Month.entries.firstOrNull { month ->
            val names = listOf(month.getDisplayName(TextStyle.FULL, Locale.ENGLISH), month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), HEBREW[month.ordinal]).map(String::lowercase)
            said in names || said == "מרס" && month == Month.MARCH
        }
    }
    val HEBREW = listOf("ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר")

    /** The last day of each sign, as month * 100 + day. */
    private val SIGNS = listOf(
        119 to ("גדי" to "Capricorn"), 218 to ("דלי" to "Aquarius"), 320 to ("דגים" to "Pisces"), 419 to ("טלה" to "Aries"), 520 to ("שור" to "Taurus"), 620 to ("תאומים" to "Gemini"), 722 to ("סרטן" to "Cancer"),
        822 to ("אריה" to "Leo"), 922 to ("בתולה" to "Virgo"), 1022 to ("מאזניים" to "Libra"), 1121 to ("עקרב" to "Scorpio"), 1221 to ("קשת" to "Sagittarius"), 1231 to ("גדי" to "Capricorn"),
    )
    fun sign(day: LocalDate): LocalizedText = SIGNS.first { day.monthValue * 100 + day.dayOfMonth <= it.first }.second.let { LocalizedText(it.first, it.second) }
}
