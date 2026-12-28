package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime

/**
 * "Remind me that I have tomorrow a doctor at eight": Hebrew puts the day in the middle, and without this it would ring tonight.
 * Also "I have a flight on Sunday at six, wake me at three", where the day was said only in the first half.
 */
internal object DayInside {
    private const val DAY = """מחרתיים|מחר|היום|הערב|ב?יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)(?: הבא| הקרוב)?|בשבת(?: הבאה| הקרובה)?"""
    private const val EN_DAY = """tomorrow|today|tonight|(?:on )?(?:sun|mon|tues|wednes|thurs|fri|satur)day"""
    private const val HAVE = """יש (?:לי|לנו)|(?:אני )?(?:צריך|צריכה|חייב|חייבת)"""
    private val HE = Regex("""^(.*?(?:תזכיר|תזכירי|הזכר|הזכירי|תזכורת)(?: לי| לנו)?) (?:על זה )?ש(?:($DAY) )?($HAVE)(?: ($DAY))? (.+)$""")
    private val EN = Regex("""^(.*?\bremind me) (?:that )?(?:($EN_DAY) )?(i have|i[’']ve got|i need to|i have to)( .+)$""", RegexOption.IGNORE_CASE)
    /** "Remind me to buy tomorrow milk", "a reminder about tomorrow at eight that ...". */
    private val TO_DO = Regex("""^((?:תזכיר|תזכירי|הזכר|הזכירי)(?: לי| לנו)?) (ל\p{L}{2,}) ($DAY)(?: (ב(?:שעה )?-?(?!ית)\S+(?: (?:ו(?:חצי|רבע|עשרה|עשרים)|בבוקר|בערב|בצהריים|בלילה))*))? (.+)$""")
    /** "Remind me tomorrow to call Mom at five" is about five, and not about nine with "at five" in the text. */
    private val DAY_FIRST = Regex("""^((?:.* )?remind me|(?:תזכיר|תזכירי|הזכר|הזכירי)(?: לי| לנו)?) ($DAY|$EN_DAY) (to .+?|ל\p{L}{2,}(?: .+?)?) ((?:at |ב-?(?:שעה )?)\S+(?: (?:ו(?:חצי|רבע|עשרה|עשרים)|בבוקר|בערב|בצהריים|בלילה|[ap]\.?m\.?|thirty))*)$""", RegexOption.IGNORE_CASE)
    private const val REMIND = """(?:.* )?remind me|(?:תזכיר|תזכירי|הזכר|הזכירי)(?: לי| לנו)?"""
    /** "Ten minutes before five to leave": five is an hour and no event. */
    private val BEFORE_HOUR = Regex("""^($REMIND) (.+?) (?:לפני|before) ((?:\S+ ){1,3}?)(ל\p{L}{2,}.*|to .+)$""", RegexOption.IGNORE_CASE)
    private val WEEK_START = Regex("""^((?:תזכיר|תזכירי) לי) בתחילת ה?שבוע(?: הבא| הקרוב)? """)
    private val WEEK_START_EN = Regex("""^(remind me) (?:at|in) the (?:beginning|start) of (?:the|next) week """, RegexOption.IGNORE_CASE)
    private val MONTH = Regex("""^((?:תזכיר|תזכירי) לי) (?:בחודש )?(ב?(?:ינואר|פברואר|מרץ|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)) (?=ל)""")
    private val MONTH_EN = Regex("""^(remind me) in (january|february|march|april|may|june|july|august|september|october|november|december) (?=to )""", RegexOption.IGNORE_CASE)
    private val LUNCH = Regex("""^(remind me) (?:at|around) (?:lunch(?: ?time)?|noon time) """, RegexOption.IGNORE_CASE)
    private val ABOUT = Regex("""^(?:שים|שימי|תשים|תשימי|תוסיף|תוסיפי|תרשום|תרשמי|תיצור|תקבע|תקבעי)(?: לי)? תזכורת על (?=(?:$DAY) .*ש)""")
    private val EN_THAT = Regex("""^((?:.* )?remind me) (?=(?:i have|i[’']ve got) )""", RegexOption.IGNORE_CASE)
    private val HOUR = Regex("""^(.+?) (ב(?:שעה )?(?:-)?\S+(?: (?:ו\S+|בבוקר|בערב|בצהריים|אחר הצהריים|אחרי הצהריים|בלילה))*)$""")
    private val HOUR_EN = Regex("""^(.+?) (at \S+(?: ?[ap]\.?m\.?| thirty| in the (?:morning|evening|afternoon))*)$""", RegexOption.IGNORE_CASE)

    /** The same words with the day and the hour first. The same text when the day is not in the middle. */
    fun order(text: String, now: LocalDateTime): String {
        val said = text.trim().trimEnd('.', '!').replace(ABOUT, "תזכיר לי ").replace(EN_THAT, "$1 that ")
            .replace(WEEK_START, "$1 ביום ראשון ").replace(WEEK_START_EN, "$1 on sunday ").replace(MONTH, "$1 ב-1 $2 ").replace(MONTH_EN, "$1 on $2 1 ").replace(LUNCH, "$1 at noon ")
        BEFORE_HOUR.matchEntire(said)?.destructured?.let { (start, long, hour, what) ->
            val seconds = parseDuration(words(long)); val at = saidTime(hour, now)?.takeIf { !it.onlyDay }?.time
            val time = if (seconds == null || at == null) null else at.minusSeconds(seconds).takeIf { it > now && it.toLocalDate() == at.toLocalDate() }
            if (time != null && time.toLocalDate() <= now.toLocalDate().plusDays(1)) {
                val clock = "%02d:%02d".format(java.util.Locale.US, time.hour, time.minute); val tomorrow = time.toLocalDate() > now.toLocalDate()
                return if (what.startsWith("to ", true)) "$start ${if (tomorrow) "tomorrow " else ""}at $clock $what" else "$start ${if (tomorrow) "מחר " else ""}ב-$clock $what"
            }
        }
        TO_DO.matchEntire(said)?.destructured?.let { (start, verb, day, hour, what) ->
            val at = hour.takeIf { it.isNotEmpty() && parseTime(words("$day $it"), now) != null }
            val rest = if (at == null && hour.isNotEmpty()) "$hour $what" else what
            if (at == null) HOUR.matchEntire(rest)?.destructured?.let { (first, last) -> if (parseTime(words("$day $last"), now) != null) return "$start ${if (day.startsWith("יום")) "ב" else ""}$day $last $verb $first" }
            // "To buy tomorrow at five": the end is the hour, and the words are only the verb.
            if (at != null || parseTime(words("$day $rest"), now) == null) return "$start ${if (day.startsWith("יום")) "ב" else ""}$day${at?.let { " $it" }.orEmpty()} $verb $rest"
        }
        DAY_FIRST.matchEntire(said)?.destructured?.let { (start, day, what, hour) -> if (saidTime("$day $hour", now)?.onlyDay == false && saidTime(day, now)?.onlyDay == true) return "$start $day $hour $what" }
        (HE.matchEntire(said) ?: EN.matchEntire(said)?.takeIf { it.groups[2] != null })?.let { found ->
            // Five parts in Hebrew: the start, the day before, "I have", the day after, and what it is. English has no day after.
            val hebrew = found.groups.size == 6
            val day = found.groups[2]?.value ?: (if (hebrew) found.groups[4]?.value else null) ?: return text
            val thing = found.groupValues.last().trim()
            val (what, hour) = (if (hebrew) HOUR else HOUR_EN).matchEntire(thing)?.destructured?.let { (what, hour) -> if (parseTime(words("$day $hour"), now) != null) what to " $hour" else null } ?: (thing to "")
            if (parseTime(words(day + hour), now) == null) return text
            return "${found.groupValues[1]} ${if (day.startsWith("יום")) "ב" else ""}$day$hour ${if (hebrew) "ש" else "that "}${found.groupValues[3]} $what"
        }
        return if (said.length == text.trim().trimEnd('.', '!').length) text else said
    }

    private val FIRST = Regex("""^((?:יש לי|יש לנו|i have|i[’']ve got|we have) .+?)[\s,.]+(?:(?:אז|ו|so|and|please|בבקשה) ?)*((?:תזכיר|תזכירי|תעיר|תעירי|remind|wake)(?: לי| אותי| me)?(?: up)?(?: על זה| about it| of it)?)(?: (.+))?$""", RegexOption.IGNORE_CASE)
    private val BEFORE = Regex("""^(.+?) (?:לפני|לפני זה|לפני כן|before|earlier|before that)$|^לפני (.+)$""", RegexOption.IGNORE_CASE)

    fun statement(text: String, now: LocalDateTime, one: (String) -> ActionCall?): ActionCall? {
        val (first, ask, rest) = FIRST.matchEntire(text.trim().trimEnd('.', '!'))?.destructured ?: return null
        val hebrew = first.startsWith("יש")
        val wakes = ask.startsWith("תע") || ask.startsWith("wake", ignoreCase = true)
        val event = one(if (hebrew) "תזכיר לי ש$first" else "remind me that $first")?.takeIf { it.id == "reminder_set" && "text" in it.arguments } ?: return null
        val at = (event.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        if (rest.isEmpty()) return event.takeIf { !wakes && at != null }
        BEFORE.matchEntire(rest)?.let { found ->
            val seconds = parseDuration(words(found.groupValues.drop(1).first { it.isNotEmpty() })) ?: return null
            val time = at?.minusSeconds(seconds)?.takeIf { it > now } ?: return null
            return if (wakes) ActionCall("alarm_set", mapOf("time" to time.toString())) else ActionCall(event.id, event.arguments + ("time" to time.toString()))
        }
        val call = one(if (wakes) "${if (hebrew) "תעיר אותי" else "wake me"} $rest" else if (hebrew) "תזכיר לי $rest ש$first" else "remind me $rest that $first") ?: return null
        val own = (call.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return null
        if (wakes && call.id != "alarm_set" || !wakes && call.id != "reminder_set") return null
        val what = if (wakes) call.arguments else call.arguments + ("text" to event.arguments.getValue("text"))
        // Only an hour was said, so it is the day of what comes. After it would be too late, and then nothing is guessed.
        if (at == null || SAYS_DAY.containsMatchIn(rest)) return ActionCall(call.id, what)
        val hour = own.toLocalTime().let { if (wakes && it.hour >= 12 && at.toLocalTime() <= it) it.minusHours(12) else it }
        val time = at.toLocalDate().atTime(hour).takeIf { it <= at && it > now } ?: return null
        return ActionCall(call.id, what + ("time" to time.toString()))
    }

    private val SAYS_DAY = Regex("""$DAY|$EN_DAY|יום לפני|day before""", RegexOption.IGNORE_CASE)
}
