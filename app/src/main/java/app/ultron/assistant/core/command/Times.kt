package app.ultron.assistant.core.command

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private enum class Part(val hour: Int) { MORNING(8), NOON(12), AFTERNOON(16), EVENING(19), NIGHT(21), DAWN(4) }

private fun <T> table(vararg entries: Pair<String, T>): Map<List<String>, T> =
    entries.flatMap { (names, value) -> names.split('|').map { it.split(' ') to value } }.toMap()

private val PARTS = table(
    "morning|בבוקר|בוקר" to Part.MORNING, "לפנות בוקר|לפנות הבוקר" to Part.DAWN,
    "noon|midday|בצהריים|צהריים|בצהרים|צהרים" to Part.NOON,
    "afternoon|אחר הצהריים|אחרי הצהריים|אחר הצהרים|אחהצ" to Part.AFTERNOON,
    "evening|בערב|ערב" to Part.EVENING,
    "night|בלילה|לילה|before bed|before bedtime|before sleep|לפני השינה" to Part.NIGHT,
)
private val TODAY_PARTS = table(
    "this morning|הבוקר" to Part.MORNING, "this afternoon" to Part.AFTERNOON,
    "tonight|this evening|הערב" to Part.EVENING, "הלילה" to Part.NIGHT,
)
private val DAYS_AHEAD = table(
    "today|todays|היום" to 0L, "tomorrow|tomorrows|מחר" to 1L, "day after tomorrow|מחרתיים" to 2L,
)
private val WEEKDAYS = table(
    "sunday|יום ראשון|ראשון|יום א" to DayOfWeek.SUNDAY, "monday|יום שני|יום ב" to DayOfWeek.MONDAY,
    "tuesday|יום שלישי|שלישי|יום ג" to DayOfWeek.TUESDAY, "wednesday|יום רביעי|רביעי|יום ד" to DayOfWeek.WEDNESDAY,
    "thursday|יום חמישי|חמישי|יום ה" to DayOfWeek.THURSDAY, "friday|יום שישי|שישי|יום ו" to DayOfWeek.FRIDAY,
    "saturday|יום שבת|שבת" to DayOfWeek.SATURDAY,
)
private val MONTHS = table(
    "january|ינואר" to 1, "february|פברואר" to 2, "march|מרץ|מרס" to 3, "april|אפריל" to 4, "may|מאי" to 5,
    "june|יוני" to 6, "july|יולי" to 7, "august|אוגוסט" to 8, "september|ספטמבר" to 9, "october|אוקטובר" to 10,
    "november|נובמבר" to 11, "december|דצמבר" to 12,
)
private val DAY_STARTS = (DAYS_AHEAD.keys + WEEKDAYS.keys).map { it.first() }.toSet()
private val WORK_WEEK = listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)
/** In Israel people work from Sunday to Thursday, in any language. Tests set the zone. */
internal var homeZone: () -> String = { java.time.ZoneId.systemDefault().id }
internal fun inIsrael() = homeZone() in setOf("Asia/Jerusalem", "Asia/Tel_Aviv", "Israel")
private fun workWeekEnglish() = if (inIsrael()) WORK_WEEK else listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

private fun <T> Map<List<String>, T>.at(words: List<String>, position: Int): Pair<T, Int>? =
    entries.filter { (names, _) -> words.size >= position + names.size && words.subList(position, position + names.size) == names }
        .maxByOrNull { it.key.size }?.let { it.value to it.key.size }

/** An hour as it was said. [certain] is false when 7 could still mean 7 in the evening. */
private data class Said(val hour: Int, val minute: Int, val certain: Boolean)

/** [onlyDay] is true for "tomorrow" and false for "tomorrow at 5" or "tomorrow morning". */
data class SaidTime(val time: LocalDateTime, val onlyDay: Boolean)

/** Reads a day and a time in any order. Returns null when any word does not fit. */
fun parseTime(input: List<String>, now: LocalDateTime): LocalDateTime? = nextWeek(input, now) ?: weekend(input, now) ?: readTime(input, now)?.time

private val WEEKEND = setOf("weekend", "בסופש", "לסופש")

/** "On the weekend" and "בסוף השבוע בעשר" are the next Friday. */
private fun weekend(input: List<String>, now: LocalDateTime): LocalDateTime? {
    val plain = input.joinToString(" ").replace(Regex("(?<!\\p{L})[בל]סוף (?:ה)?שבוע(?!\\p{L})"), "בסופש").split(' ')
    if (plain.none { it in WEEKEND }) return null
    return readTime(listOf("friday") + plain.filterNot { it in WEEKEND || it in setOf("this", "the", "on", "at", "over", "next", "הזה", "הקרוב") }, now)?.time
}

private val MONTHS_AHEAD = setOf("month", "months", "חודש", "חודשים")
private val YEARS_AHEAD = setOf("year", "years", "שנה", "שנים")

/** "In a month", "בעוד חודשיים", "in two years": these have no fixed length, so the calendar counts them. */
private fun monthsAhead(words: List<String>, now: LocalDateTime): LocalDateTime? {
    if (words[0] !in setOf("in", "בעוד", "עוד")) return null
    val rest = words.drop(1)
    if (rest == listOf("חודשיים")) return now.plusMonths(2)
    if (rest == listOf("שנתיים")) return now.plusYears(2)
    val unit = rest.lastOrNull()?.takeIf { it in MONTHS_AHEAD || it in YEARS_AHEAD } ?: return null
    val count = if (rest.size == 1) 1.0 else parseNumber(rest.dropLast(1)) ?: return null
    if (count % 1.0 != 0.0 || count !in 1.0..600.0) return null
    return if (unit in MONTHS_AHEAD) now.plusMonths(count.toLong()) else now.plusYears(count.toLong())
}

private val NEXT_WEEK = listOf(listOf("next", "week"), listOf("שבוע", "הבא"), listOf("בשבוע", "הבא"), listOf("לשבוע", "הבא"))

/** "Next week", "next week at 10" and "ביום ראשון בשבוע הבא". The week starts on Sunday. */
private fun nextWeek(input: List<String>, now: LocalDateTime): LocalDateTime? {
    val at = input.indices.firstOrNull { i -> NEXT_WEEK.any { it == input.drop(i).take(2) } } ?: return null
    val rest = input.take(at) + input.drop(at + 2)
    val week = now.toLocalDate().plusDays(7)
    if (rest.isEmpty()) return week.atTime(9, 0)
    val found = readTime(rest, week.atStartOfDay()) ?: return null
    if (rest.indices.none { WEEKDAYS.at(rest.map { word -> word.removePrefix("ב") }, it) != null }) return found.time.takeIf { it.toLocalDate() == week }
    val sunday = now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.SUNDAY))
    return sunday.with(TemporalAdjusters.nextOrSame(found.time.dayOfWeek)).atTime(found.time.toLocalTime())
}

/** Reads what the phrases or the AI gave: "2026-12-23T17:00", "2026-12-23" for a whole day, or words. */
fun saidTime(text: String, now: LocalDateTime): SaidTime? =
    runCatching { SaidTime(LocalDateTime.parse(text), false) }.recoverCatching { SaidTime(LocalDate.parse(text).atTime(9, 0), true) }.getOrNull() ?: readTime(words(text), now)

private val TEN_MORE = mapOf("אחת" to 11, "שתים" to 12, "שתיים" to 12, "שלוש" to 13, "ארבע" to 14, "חמש" to 15, "שש" to 16, "שבע" to 17, "שמונה" to 18, "תשע" to 19)
private fun tenMore(word: String): Pair<String, Int>? = (0..minOf(2, word.length)).firstNotNullOfOrNull { cut -> TEN_MORE[word.drop(cut)]?.takeIf { word.take(cut).all { it in "בלהומ" } }?.let { word.take(cut) to it } }

private val TWENTY_MORE = mapOf("ואחת" to 21, "ושתיים" to 22, "ושתים" to 22, "ושלוש" to 23)

/** "אחת עשרה" is 11, and "עשרים ושתיים" is 22. With the small words before it, such as "ב". */
private fun twoWords(word: String?, next: String?): String? = when {
    word == null || next == null -> null
    next == "עשרה" -> tenMore(word)?.let { it.first + it.second }
    next in TWENTY_MORE && word.length in 5..6 && word.endsWith("עשרים") && word[0] in "בלהע" -> word.removeSuffix("עשרים") + TWENTY_MORE[next]
    else -> null
}

/** Whether [next] belongs to the hour before it: "אחת עשרה" is eleven, and not one o'clock and ten. */
internal fun isTeen(word: String?, next: String?) = twoWords(word, next) != null

/** "באחת עשרה" as "ב11". */
private fun joinTeens(input: List<String>): List<String> = buildList {
    var i = 0
    while (i < input.size) {
        val joined = twoWords(input[i], input.getOrNull(i + 1))
        add(joined ?: input[i]); i += if (joined == null) 1 else 2
    }
}

private val SHABBAT_ENDS = setOf("מוצאי", "במוצאי", "למוצאי", "מוצש", "במוצש")
private val PARTS_SAID = setOf("בערב", "בלילה")

fun readTime(said: List<String>, now: LocalDateTime): SaidTime? {
    if (said.isEmpty()) return null
    val input = joinTeens(said).let { all ->
        // Shabbat is always over at nine in the evening, in summer too.
        val at = all.indexOfFirst { it in SHABBAT_ENDS }
        if (at < 0 || all[at].endsWith("מוצאי") && all.getOrNull(at + 1) != "שבת") all else all.take(at) + "שבת" + (if (all.any(PARTS_SAID::contains)) emptyList() else listOf("בלילה")) + all.drop(at + if (all[at].endsWith("מוצאי")) 2 else 1)
    }
    relative(input)?.let { return SaidTime(now.plusSeconds(it).truncatedTo(ChronoUnit.MINUTES).let { t -> if (it % 60 == 0L && it >= 60) t else now.plusSeconds(it) }, false) }

    monthsAhead(input, now)?.let { return SaidTime(it.truncatedTo(ChronoUnit.MINUTES), false) }

    val words = input.filterNot { it in setOf("הקרוב", "הקרובה", "at", "on", "in", "the", "of", "oclock", "בשעה", "השעה", "שעה", "by") }
        // "This Friday" is the next one.
        .let { all -> all.filterIndexed { i, word -> word !in setOf("this", "coming") || WEEKDAYS.at(all, i + 1) == null && all.getOrNull(i + 1) != "coming" } }
        .map { word -> if (word.length > 1 && word[0] == 'ב' && !known(word)) word.drop(1) else word }
        // "למחר" and "ליום שלישי". Before an hour the same letter means "to": "רבע לשמונה".
        .let { all -> if (all.firstOrNull()?.startsWith("ל") == true && all[0].drop(1) in DAY_STARTS) listOf(all[0].drop(1)) + all.drop(1) else all }
    if (words.isEmpty()) return null
    var date: LocalDate? = null
    var part: Part? = null
    var hourSaid: Said? = null
    var named = false
    var position = 0
    while (position < words.size) {
        val today = TODAY_PARTS.at(words, position)
        val days = DAYS_AHEAD.at(words, position)
        val partHere = PARTS.at(words, position) ?: PARTS.at(input, position).takeIf { input.size == words.size }
        val next = if (words[position] == "next") 1 else 0
        val weekday = WEEKDAYS.at(words, position + next)
        val calendar = date(words, position, now)
        val clock = clock(words, position)
        when {
            today != null && date == null && part == null -> { date = now.toLocalDate(); part = today.first; position += today.second }
            days != null && date == null -> { date = now.toLocalDate().plusDays(days.first); position += days.second; named = true }
            calendar != null && date == null -> { date = calendar.first; position += calendar.second; named = true }
            weekday != null && date == null -> {
                date = now.toLocalDate().with(TemporalAdjusters.next(weekday.first))
                position += weekday.second + next
                // "ביום חמישי הבא" is the same as "next thursday".
                if (words.getOrNull(position) in setOf("הבא", "הבאה")) position++
                named = true
            }
            partHere != null && part == null -> { part = partHere.first; position += partHere.second }
            clock != null && hourSaid == null -> { hourSaid = clock.first; position += clock.second }
            else -> return null
        }
    }
    val time = hourSaid ?: return LocalDateTime.of(date ?: now.toLocalDate(), LocalTime.of(part?.hour ?: 9, 0))
        .let { if (date == null && it <= now) it.plusDays(1) else it }
        // "This evening", said when it is evening: in an hour, as long as that is still today.
        .let { if (part != null && it <= now && date == now.toLocalDate()) now.plusHours(1).withSecond(0).withNano(0).takeIf { later -> later.toLocalDate() == date } ?: it else it }
        .let { SaidTime(it, part == null) }
    val hour = resolveHour(time, part, named && date != now.toLocalDate())
    if (hour != null) {
        // "tonight at 1" is after midnight, so it belongs to the next day.
        val late = part == Part.NIGHT && hour < 5 && date == now.toLocalDate()
        val result = LocalDateTime.of(date ?: now.toLocalDate(), LocalTime.of(hour, time.minute)).plusDays(if (late) 1 else 0)
        return SaidTime(if (date == null && result <= now) result.plusDays(1) else result, false)
    }
    // Only "7": take the next time a clock shows it.
    val first = LocalDateTime.of(now.toLocalDate(), LocalTime.of(time.hour % 12, time.minute))
    return SaidTime(generateSequence(first) { it.plusHours(12) }.first { it > now }, false)
}

private fun known(word: String) = PARTS.keys.any { it.first() == word } || word == "בבוקר"

private fun resolveHour(said: Said, part: Part?, otherDay: Boolean): Int? = when {
    said.certain -> said.hour
    part == Part.MORNING || part == Part.DAWN -> said.hour % 12
    part == Part.NOON -> if (said.hour in 10..12) said.hour else said.hour + 12
    part == Part.AFTERNOON || part == Part.EVENING -> said.hour % 12 + 12
    part == Part.NIGHT -> if (said.hour == 12) 0 else if (said.hour < 5) said.hour else said.hour + 12
    otherDay -> if (said.hour in 1..6) said.hour + 12 else said.hour
    else -> null
}

private fun relative(words: List<String>): Long? = when (words[0]) {
    "in" -> parseDuration(words.drop(1))
    "בעוד", "עוד" -> parseDuration(words.drop(1))
    else -> if (words.last() == "now" && words.getOrNull(words.size - 2) == "from") parseDuration(words.dropLast(2)) else null
}

/** "הראשון לינואר", "the third of march". Without a month these are days of the week, or nothing. */
private val ORDINALS = mapOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9, "tenth" to 10) +
    listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שביעי", "שמיני", "תשיעי", "עשירי").flatMapIndexed { i, word -> listOf(word to i + 1, "ה$word" to i + 1) }

/** Days with the same date every year, as month and day. */
private val FIXED_DAYS: Map<List<String>, Pair<Int, Int>> = mapOf(
    "christmas" to (12 to 25), "christmas day" to (12 to 25), "christmas eve" to (12 to 24), "new years eve" to (12 to 31), "new years day" to (1 to 1), "new years" to (1 to 1), "new year" to (1 to 1),
    "halloween" to (10 to 31), "valentines day" to (2 to 14), "april fools" to (4 to 1), "april fools day" to (4 to 1),
    "חג המולד" to (12 to 25), "סילבסטר" to (12 to 31), "הסילבסטר" to (12 to 31), "האלווין" to (10 to 31), "ולנטיין" to (2 to 14), "ולנטיינס" to (2 to 14), "ולנטיינס דיי" to (2 to 14), "אחד באפריל" to (4 to 1),
).mapKeys { it.key.split(' ') }

/** How many months ahead, and whether it is the last day or the first one. */
private val MONTH_EDGES: Map<List<String>, Pair<Long, Boolean>> = mapOf(
    "end month" to (0L to true), "end this month" to (0L to true), "last day month" to (0L to true), "סוף החודש" to (0L to true), "סוף חודש" to (0L to true),
    "end next month" to (1L to true), "סוף החודש הבא" to (1L to true), "סוף חודש הבא" to (1L to true),
    "beginning month" to (1L to false), "start month" to (1L to false), "תחילת החודש" to (1L to false), "תחילת חודש" to (1L to false),
    "beginning next month" to (1L to false), "start next month" to (1L to false), "תחילת החודש הבא" to (1L to false), "תחילת חודש הבא" to (1L to false), "ראשון לחודש הבא" to (1L to false), "ראשון לחודש" to (1L to false),
).mapKeys { it.key.split(' ') }

private val MIDDLE = listOf("middle month", "mid month", "אמצע החודש", "אמצע חודש").associate { it.split(' ') to 15 }

private fun date(words: List<String>, position: Int, now: LocalDateTime): Pair<LocalDate, Int>? {
    fun build(day: Int?, month: Int?, year: Int? = null): LocalDate? {
        if (day == null || month == null) return null
        return runCatching {
            val date = LocalDate.of(year ?: now.year, month, day)
            if (year == null && date < now.toLocalDate()) date.plusYears(1) else date
        }.getOrNull()
    }
    /** "May 14 1948". */
    fun yearAt(at: Int): Int? = words.getOrNull(at)?.takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it in 1800..2199 }
    FIXED_DAYS.at(words, position)?.let { (day, used) -> build(day.second, day.first)?.let { return it to used } }
    // "At the end of the month", "בתחילת החודש הבא". Small words were already taken out.
    MIDDLE.at(words, position)?.let { (_, used) -> return now.toLocalDate().withDayOfMonth(15).let { if (it < now.toLocalDate()) it.plusMonths(1) else it } to used }
    MONTH_EDGES.at(words, position)?.let { (edge, used) ->
        val month = now.toLocalDate().withDayOfMonth(1).plusMonths(edge.first)
        return (if (edge.second) month.plusMonths(1).minusDays(1) else month) to used
    }
    val word = words[position]
    Regex("""(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?""").matchEntire(word)?.destructured?.let { (day, month, year) ->
        build(day.toInt(), month.toInt(), year.toIntOrNull()?.let { if (it < 100) 2000 + it else it })?.let { return it to 1 }
    }
    val day = word.toIntOrNull() ?: ORDINALS[word]
    val following = words.getOrNull(position + 1)
    if (day != null && following != null) {
        val ordinal = if (following in setOf("st", "nd", "rd", "th")) 1 else 0
        val at = position + 1 + ordinal
        val month = words.getOrNull(at)?.let { MONTHS[listOf(it.removePrefix("ל").removePrefix("ב"))] ?: MONTHS[listOf(it)] }
        val year = yearAt(at + 1)
        build(day, month, year)?.let { return it to 2 + ordinal + if (year != null) 1 else 0 }
    }
    // "ב-15 לחודש" and "on the 15th".
    if (word.toIntOrNull() != null && day in 1..31 && (following in setOf("לחודש", "בחודש") || following in setOf("st", "nd", "rd", "th"))) {
        (0L..12L).firstNotNullOfOrNull { ahead -> runCatching { now.toLocalDate().withDayOfMonth(1).plusMonths(ahead).withDayOfMonth(day!!) }.getOrNull()?.takeIf { it > now.toLocalDate() } }?.let { return it to 2 }
    }
    val month = MONTHS[listOf(word)]
    if (month != null && following?.toIntOrNull() != null) {
        val ordinal = if (words.getOrNull(position + 2) in setOf("st", "nd", "rd", "th")) 1 else 0
        val year = yearAt(position + 2 + ordinal)
        build(following.toInt(), month, year)?.let { return it to 2 + ordinal + if (year != null) 1 else 0 }
    }
    return null
}

private fun clock(words: List<String>, position: Int): Pair<Said, Int>? {
    val rest = words.drop(position)
    val word = rest[0]
    fun hour(text: String?): Int? = text?.let { parseNumber(listOf(it))?.takeIf { h -> h % 1.0 == 0.0 }?.toInt()?.takeIf { h -> h in 0..23 } }
    fun said(hour: Int, minute: Int, used: Int): Pair<Said, Int> {
        val suffix = rest.getOrNull(used)
        return when {
            suffix == "am" && hour in 1..12 -> Said(hour % 12, minute, true) to used + 1
            suffix == "pm" && hour in 1..12 -> Said(hour % 12 + 12, minute, true) to used + 1
            else -> Said(hour, minute, hour > 12 || hour == 0) to used
        }
    }
    // "כל יום שני" is Monday. The hour is called "שתיים".
    if (word == "שני") return null
    if (word == "midnight" || word == "חצות") return Said(0, 0, true) to 1
    Regex("""(\d{1,2}):(\d{2})""").matchEntire(word)?.destructured?.let { (h, m) ->
        if (h.toInt() > 23 || m.toInt() > 59) return null
        // "07:30" is how a 24-hour clock is written.
        val result = said(h.toInt(), m.toInt(), 1)
        return if (h.startsWith("0")) result.first.copy(certain = true) to result.second else result
    }
    // "quarter to eight", "עשרה לשמונה", "half past seven"
    val offset = when (word) {
        "half", "חצי" -> 30
        "quarter", "רבע" -> 15
        "a" -> if (rest.getOrNull(1) == "quarter") return clock(words, position + 1)?.let { it.first to it.second + 1 } else return null
        else -> parseNumber(listOf(word))?.toInt()?.takeIf { it in 1..29 }
    }
    if (offset != null) {
        val skip = if (rest.getOrNull(1) in setOf("minutes", "דקות") || word == "רבע" && rest.getOrNull(1) == "שעה") 2 else 1
        val link = rest.getOrNull(skip)
        val target = when {
            link in setOf("to", "past", "אחרי", "לפני", "before") -> hour(rest.getOrNull(skip + 1))
            link != null && link.startsWith("ל") -> hour(link.drop(1))
            else -> null
        }
        if (target != null) {
            val used = skip + if (link!!.startsWith("ל") && link != "לפני") 1 else 2
            val before = link == "to" || link == "before" || link.startsWith("ל")
            return if (before) said(if (target <= 1) target + 11 else target - 1, 60 - offset, used) else said(target, offset, used)
        }
    }
    val hour = hour(word) ?: return null
    val following = rest.getOrNull(1)
    // "שבע פחות רבע", "שמונה פחות עשרה".
    if (following == "פחות") rest.getOrNull(2)?.let { if (it == "רבע") 15 else parseNumber(listOf(it))?.toInt() }?.takeIf { it in 1..29 }?.let { return said(if (hour <= 1) hour + 11 else hour - 1, 60 - it, if (rest.getOrNull(3) == "דקות") 4 else 3) }
    // "שבע אפס חמש", "eight oh five".
    if (following in setOf("אפס", "oh")) rest.getOrNull(2)?.let { parseNumber(listOf(it)) }?.toInt()?.takeIf { it in 0..9 && (following == "אפס" || it > 0) }?.let { return said(hour, it, 3) }
    val minute = when (following) {
        "וחצי" -> 30
        "ורבע" -> 15
        null -> null
        "עשרים", "שלושים", "ארבעים", "חמישים" -> parseNumber(listOf(following))?.toInt() // "שבע ארבעים וחמש"
        else -> if (following.startsWith("ו") || !following.isHebrew()) {
            // "6 45" is how a phone often writes what it heard. "8 20 eggs" is rare, and "8 3" is no time.
            parseNumber(listOf(following))?.toInt()?.takeIf { it in 5..59 && (following.startsWith("ו") || following.none(Char::isDigit) || word.all(Char::isDigit) && following.length == 2 && it % 5 == 0) }
        } else null
    } ?: return said(hour, 0, 1)
    val more = rest.getOrNull(2)?.let { parseNumber(listOf(it)) }?.toInt()?.takeIf { minute >= 20 && minute % 10 == 0 && it in 1..9 }
    val used = 2 + if (more != null) 1 else 0
    return said(hour, minute + (more ?: 0), used + if (rest.getOrNull(used) in setOf("דקות", "minutes")) 1 else 0)
}

/** Whether a day of the week is named, as in "ביום ראשון בשמונה". */
internal fun namesWeekday(said: List<String>): Boolean = said.map { if (it.length > 2) it.removePrefix("ב") else it }.let { all -> all.indices.any { WEEKDAYS.at(all, it) != null } }

/** Reads "every day", "כל יום שלישי", "on weekdays". */
fun parseDays(words: List<String>): List<DayOfWeek>? {
    val text = words.joinToString(" ")
    return when (text) {
        "every day", "daily", "once a day", "each day", "כל יום", "יומי", "פעם ביום" -> DayOfWeek.entries
        "every day except saturday", "every day but saturday", "every day except shabbat", "כל יום חוץ משבת", "כל יום חוץ מיום שבת", "לכל יום חוץ משבת", "כל הימים חוץ משבת" -> DayOfWeek.entries - DayOfWeek.SATURDAY
        "every day except friday and saturday", "every day except the weekend", "כל יום חוץ משישי שבת", "כל יום חוץ משישי ושבת", "כל יום חוץ מסוף שבוע" -> WORK_WEEK
        "every day except sunday", "every day but sunday", "כל יום חוץ מראשון", "כל יום חוץ מיום ראשון" -> DayOfWeek.entries - DayOfWeek.SUNDAY
        "every day except friday", "every day but friday", "כל יום חוץ משישי", "כל יום חוץ מיום שישי" -> DayOfWeek.entries - DayOfWeek.FRIDAY
        "every morning", "every evening", "every night", "כל בוקר", "כל ערב", "כל לילה" -> DayOfWeek.entries
        "weekdays", "on weekdays", "every weekday", "work days", "on work days" -> workWeekEnglish()
        "בימי חול", "ימי חול", "כל יום חול", "לכל יום חול", "כל יום עבודה", "בימי עבודה", "ימי עבודה", "באמצע השבוע", "בימים א עד ה", "ימים א עד ה", "בימי השבוע" -> WORK_WEEK
        "weekends", "on weekends", "every weekend", "כל סוף שבוע", "בסופי שבוע" -> listOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        else -> {
            val rest = words.dropWhile { it in setOf("every", "on", "כל", "לכל", "בכל", "בימי", "בימים", "לימי", "לימים", "ימי", "ימים") }
            if (rest.size == words.size && words.size < 2) return null
            // "Sunday to Thursday", "ראשון עד חמישי".
            val until = rest.indexOfFirst { it in setOf("עד", "to", "through", "till", "until") }
            if (until > 0) {
                fun day(said: List<String>) = said.map { it.removeSuffix("s") }.let { one -> WEEKDAYS.at(one, 0)?.takeIf { it.second == one.size }?.first ?: WEEKDAYS.at(listOf("יום") + one, 0)?.takeIf { it.second == one.size + 1 }?.first }
                val from = day(rest.take(until)) ?: return null; val to = day(rest.drop(until + 1)) ?: return null
                return generateSequence(from) { if (it == to) null else it.plus(1) }.toList()
            }
            val found = mutableListOf<DayOfWeek>()
            var at = 0
            while (at < rest.size) {
                // "ראשון ושלישי", "sunday and tuesday", "ביום שני וביום רביעי".
                val here = rest.drop(at).let { if (it[0] == "and") it.drop(1) else it }
                if (here.isEmpty()) return null
                val first = here[0].let { if (it.length > 2 && it[0] == 'ו') it.drop(1) else it }.let { if (it == "ביום") "יום" else it.removeSuffix("s") }
                val next = WEEKDAYS.at(listOf(first) + here.drop(1), 0) ?: if (first == "שני") DayOfWeek.MONDAY to 1 else return null
                found += next.first
                at += next.second + if (rest[at] == "and") 1 else 0
            }
            // One day alone is a date: "on Sunday". Several days, or "every", come back each week.
            val repeats = rest.size < words.size && words[0] != "on" || words[0] == "on" && words.last().endsWith("s") && words.last() !in WEEKDAYS.keys.map { it.last() }
            found.distinct().takeIf { it.isNotEmpty() && (repeats || it.size > 1) }
        }
    }
}
