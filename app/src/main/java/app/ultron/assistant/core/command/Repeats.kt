package app.ultron.assistant.core.command

import app.ultron.assistant.core.handy.Dates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/** Says the harder ways to name days the plain way: "every morning except Saturday", "every month on the 10th", "a week before Passover". Only for alarms and reminders. */
internal object Repeats {
    private val START = Regex("""(?:please )?(?:remind me|wake me|set (?:me )?an? (?:alarm|reminder)|every (?:day|morning|evening|night))(?!\p{L}).*|(?:(?:תזכיר|תזכירי|הזכר|הזכירי) לי|(?:תעיר|תעירי) אותי|(?:(?:תשים|תשימי|שים|שימי|תכוון|תכווני) )(?:לי )?(?:שעון|תזכורת|השכמה)|כל (?:יום|בוקר|ערב|לילה))(?!\p{L}).*""", RegexOption.IGNORE_CASE)

    /** "שעון לשבע כל יום חוץ משבת" has no verb, and "wake me at 7 except on weekends" does not say "every day". */
    private val NO_VERB = Regex("""^(שעון(?: מעורר)?|השכמה|תזכורת|alarm|reminder) (?=(?:[לב]|for |at ).*(?:כל (?:יום|בוקר|ערב)|חוץ מ|בימי|ימי|every|except|weekdays|weekends))""", RegexOption.IGNORE_CASE)
    private val NO_EVERY = Regex("""^((?:wake me|set (?:me )?an? alarm|(?:תעיר|תעירי) אותי|(?:תשים|תשימי|שים|שימי) (?:לי )?שעון) (?:(?!every |כל ).)*?),? (?=(?:except|but not) |חוץ מ)""", RegexOption.IGNORE_CASE)

    fun plain(said: String, now: LocalDateTime): String {
        val text = said.trim().replace(NO_VERB) { found -> if (found.value[0] in 'א'..'ת') "תשים ${found.value}" else "set an ${found.value}" }.replace(NO_EVERY) { found -> found.groupValues[1] + if (found.value.any { it in 'א'..'ת' }) " כל יום " else " every day " }
        if (!START.matches(text)) return said
        return except(text) ?: monthly(text) ?: before(text, now) ?: text
    }

    private val DAYS_HE = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")
    private const val HE = "(?:(?:מ|ל|ב)?(?:ה?ימי? |יום )?ב?(?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)|(?:מ|ל|ב)?סופי? ה?שבוע|(?:מ|ל|ב)?סופ[\"״]?ש)"
    private const val EN = "(?:sun|mon|tues|wednes|thurs|fri|satur)days?|shabbat|(?:the )?weekends?"
    private val EXCEPT_HE = Regex("""^(.*?)(?:(?<=\s)ל)?כל (יום|בוקר|ערב|לילה)(?! (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת))(.*?),? (?:חוץ|מלבד|פרט) ($HE(?:(?:,| )? ?ו?$HE)*)(?!\p{L})(.*)$""")
    private val EXCEPT_EN = Regex("""^(.*?)every ?(day|morning|evening|night)(.*?),? (?:except|besides|but not|but)(?: for)?(?: on)? ((?:$EN)(?:(?:,| and|, and)? (?:on )?(?:$EN))*)(?!\p{L})(.*)$""", RegexOption.IGNORE_CASE)

    private fun except(text: String): String? {
        EXCEPT_HE.matchEntire(text)?.destructured?.let { (start, part, middle, without, end) ->
            val not = DAYS_HE.filter { it in without }.toMutableSet().apply { if ("סופ" in without || "סוף" in without) addAll(listOf("שישי", "שבת")) }
            val left = DAYS_HE.filter { it !in not }.ifEmpty { return null }
            // The two reminders "כל בוקר" and "כל ערב" also say which seven o'clock.
            val when_ = when (part) { "בוקר" -> " בבוקר"; "ערב" -> " בערב"; "לילה" -> " בלילה"; else -> "" }
            val (time, rest) = timeFirst(middle + " " + end)
            return "$start${if (start.isBlank()) "" else " "}בימים ${left.joinToString(" ") { if (it == left.last() && left.size > 1) "ו$it" else it }}$time${if (time.isEmpty()) "" else when_}$rest".replace(SPACES, " ").trim().let(::verbFirst)
        }
        EXCEPT_EN.matchEntire(text)?.destructured?.let { (start, part, middle, without, end) ->
            val said = without.lowercase()
            val not = DayOfWeek.entries.filter { it.name.lowercase() in said || it == DayOfWeek.SATURDAY && "shabbat" in said || "weekend" in said && (if (inIsrael()) it == DayOfWeek.FRIDAY || it == DayOfWeek.SATURDAY else it.value > 5) }
            val left = listOf(DayOfWeek.SUNDAY).plus(DayOfWeek.entries - DayOfWeek.SUNDAY).filter { it !in not }.ifEmpty { return null }
            val (time, rest) = timeFirst("$middle $end")
            val half = if (time.isEmpty() || Regex("""[ap]\.?m""", RegexOption.IGNORE_CASE).containsMatchIn(time)) "" else when (part.lowercase()) { "morning" -> " am"; "evening", "night" -> " pm"; else -> "" }
            return "$start on ${left.joinToString(" and ") { it.name.lowercase() + "s" }}$time$half$rest".replace(SPACES, " ").trim()
        }
        return null
    }

    private val SPACES = Regex("""\s+""")
    private val HOUR = Regex("""^\s*(at \d{1,2}(?::\d\d)?(?: ?[ap]\.?m\.?)?|ב-?(?:\d{1,2}(?::\d\d)?|(?:אחת עשרה|שתים עשרה|אחת|שתיים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר)(?: ו(?:חצי|רבע))?))(?![\p{L}\d])(.*)$""", RegexOption.IGNORE_CASE)
    private fun timeFirst(text: String): Pair<String, String> = HOUR.matchEntire(text)?.let { " " + it.groupValues[1] to " " + it.groupValues[2] } ?: ("" to " $text")

    /** "כל בוקר בשבע תעיר אותי". */
    private val VERB_LAST = Regex("""(בימים .+?) ((?:תעיר|תעירי) אותי|(?:תזכיר|תזכירי) לי)(.*)""")
    private fun verbFirst(text: String) = VERB_LAST.matchEntire(text)?.destructured?.let { (days, verb, rest) -> "$verb $days$rest" } ?: text

    private val MONTH_HE = Regex("""^(.*? לי )(?:כל חודש|פעם בחודש) (?:ב-? ?)(\d{1,2})(?: (?:ל|ב)חודש)?(?![\d:.]| (?:בבוקר|בערב|בצהריים)) (.+)$""")
    private val MONTH_EN = Regex("""^(.*?remind me )(?:every|each) month on the (\d{1,2})(?:st|nd|rd|th)? (to .+)$""", RegexOption.IGNORE_CASE)
    private val FIRST_EN = Regex("""^(.*?remind me on the first )(?:day )?of the month (to .+)$""", RegexOption.IGNORE_CASE)

    private fun monthly(text: String): String? =
        MONTH_HE.matchEntire(text)?.destructured?.let { (start, day, rest) -> "${start}ב-$day לכל חודש $rest" }
            ?: MONTH_EN.matchEntire(text)?.destructured?.let { (start, day, rest) -> "${start}on the $day of every month $rest" }
            ?: FIRST_EN.matchEntire(text)?.destructured?.let { (start, rest) -> "${start}of every month $rest" }

    private val BEFORE = Regex("""^(.*?(?:remind me|(?:תזכיר|תזכירי|הזכר|הזכירי) לי)) (a day|one day|the day|two days|2 days|three days|3 days|a week|one week|two weeks|יום|יומיים|שלושה ימים|3 ימים|שבוע|שבועיים) (?:before|לפני) (.+)$""", RegexOption.IGNORE_CASE)
    private val AHEAD = mapOf("two days" to 2, "2 days" to 2, "three days" to 3, "3 days" to 3, "a week" to 7, "one week" to 7, "two weeks" to 14, "יומיים" to 2, "שלושה ימים" to 3, "3 ימים" to 3, "שבוע" to 7, "שבועיים" to 14)

    /** "Remind me a day before May 14 to buy a present". A meeting or a birthday is no date, and other commands know those. */
    private fun before(text: String, now: LocalDateTime): String? {
        val (start, ahead, rest) = BEFORE.matchEntire(text)?.destructured ?: return null
        val words = rest.trim().split(' ')
        val today = now.toLocalDate()
        val size = (minOf(4, words.size) downTo 1).firstOrNull { day(words.take(it).joinToString(" "), now) != null } ?: return null
        val left = words.drop(size).joinToString(" ").ifEmpty { return null }
        val on = day(words.take(size).joinToString(" "), now)!!.minusDays((AHEAD[ahead.lowercase()] ?: 1).toLong())
        if (on <= today) return null
        val hebrew = start.any { it in 'א'..'ת' }
        val month = if (hebrew) MONTHS[on.monthValue - 1] else on.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase()
        return if (hebrew) "$start ב-${on.dayOfMonth} ל$month $left" else "$start on $month ${on.dayOfMonth} $left"
    }

    private val MONTHS = listOf("ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר")
    private val HOLIDAY = Regex("""(?:ערב )?(?:ראש השנה|יום כיפור|סוכות|שמחת תורה|חנוכה|פורים|פסח|שבועות|יום העצמאות|passover|pesach|purim|hanukkah|chanukah|sukkot|shavuot|rosh hashanah?|yom kippur)""", RegexOption.IGNORE_CASE)
    private fun day(said: String, now: LocalDateTime): LocalDate? =
        if (HOLIDAY.matches(said)) runCatching { Dates.holiday(said, now.toLocalDate())?.second }.getOrNull() else saidTime(said, now)?.takeIf { it.onlyDay }?.time?.toLocalDate()
}
