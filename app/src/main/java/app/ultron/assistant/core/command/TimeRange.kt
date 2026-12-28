package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** "A meeting on Thursday from 10 to 11". Without this, "10 to 11" is ten minutes before eleven. */
internal object TimeRange {
    private const val HOUR_EN = """(?:\d{1,2}(?::\d\d)?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|noon)(?: thirty)?(?: ?[ap]\.?m\.?(?!\p{L}))?"""
    private const val HOUR_HE = """(?:\d{1,2}(?::\d\d)?|אחת עשרה|שתים עשרה|שתיים עשרה|אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר)(?: וחצי| ורבע)?(?: בבוקר| בצהריים| אחר הצהריים| בערב| בלילה)?"""
    private val ENGLISH = Regex("""\s(?:from|between) ($HOUR_EN) (?:to|until|till|and) ($HOUR_EN)(?!\p{L}|\d)""", RegexOption.IGNORE_CASE)
    private val HEBREW = Regex("""\s(?:מ|ב|בין )-?(?:השעה )?($HOUR_HE) (?:עד |ועד |ל)-?(?:ה?שעה )?($HOUR_HE)(?!\p{L}|\d)""")
    private val PART = Regex("""[ap]\.?m\.?$| (?:בבוקר|בצהריים|אחר הצהריים|בערב|בלילה)$""", RegexOption.IGNORE_CASE)

    fun parse(text: String, now: LocalDateTime, one: (String) -> ActionCall?): ActionCall? {
        val hebrew = HEBREW.find(text); val found = hebrew ?: ENGLISH.find(text) ?: return null
        val (from, to) = found.destructured
        // "From 3 to 5 pm": both are in the afternoon. "From 11 to 2 pm" starts in the morning.
        val part = PART.find(to)?.value
        val first = number(from, now); val last = number(to, now)
        val start = if (part != null && PART.find(from) == null && first != null && last != null && first % 720 < last % 720) "$from ${part.trim()}" else from
        val call = one(text.replaceRange(found.range, if (hebrew != null) " ב$start" else " at $start"))?.takeIf { it.id == "calendar_add" } ?: return null
        val begins = saidTime(call.arguments["time"].toString(), now)?.takeIf { !it.onlyDay }?.time ?: return null
        val gap = (last ?: return null) - (begins.hour * 60 + begins.minute)
        // An end without "am" or "pm" is the first one after the start.
        val minutes = if (part != null) Math.floorMod(gap, 1440) else Math.floorMod(gap, 720).let { if (it == 0) 720 else it }
        return if (minutes == 0) null else call.copy(arguments = call.arguments + ("minutes" to minutes.toDouble())).also { it.said = text }
    }

    /** "A vacation from January 1 to January 5" is one event of five whole days. */
    fun days(text: String, now: LocalDateTime, one: (String) -> ActionCall?): ActionCall? {
        val said = text.trim().trimEnd('.', '!')
        val hebrew = DAYS_HE.matchEntire(said); val (what, from, to, end) = (hebrew ?: DAYS_EN.matchEntire(said))?.destructured ?: return null
        // "From 1 to 5 January", and "from January 1 to 5".
        val alone = Regex("""\d{1,2}(?:st|nd|rd|th)?"""); val month = Regex("""\p{L}{3,}""")
        val start = if (alone.matches(from) && month.containsMatchIn(to)) to.replace(alone, from) else from
        val stop = if (alone.matches(to) && month.containsMatchIn(from)) from.replace(alone, to) else to
        fun day(words: String) = (if (hebrew != null) saidTime("ב$words", now) ?: saidTime(words, now) else saidTime("on $words", now) ?: saidTime(words, now))?.takeIf { it.onlyDay }?.time?.toLocalDate()
        val first = day(start) ?: return null; var last = day(stop) ?: return null
        // "From Sunday to Tuesday" is the Tuesday after that Sunday.
        if (last < first) last = if (stop.any(Char::isDigit)) last.plusYears(1) else last.plusWeeks(1)
        val count = ChronoUnit.DAYS.between(first, last) + 1
        if (count !in 2..90) return null
        fun event(where: String) = one((if (hebrew != null) "$what$where ב$start$end" else "$what$end$where on $start").trim())?.takeIf { it.id == "calendar_add" }
        val call = event("") ?: event(if (hebrew != null) " ליומן" else " to my calendar") ?: return null
        return call.copy(arguments = call.arguments + mapOf("time" to first.toString(), "minutes" to count * 1440.0)).also { it.said = text }
    }

    private val DAYS_EN = Regex("""(.+?) (?:from|between) (?:the )?((?:\S+ ){0,2}\S+?) (?:to|until|till|through|and) (?:the )?((?:\S+ ){0,2}?\S+?)( (?:to|in|on) (?:my|the) calendar)?""", RegexOption.IGNORE_CASE)
    private val DAYS_HE = Regex("""(.+) (?:מ|בין )ה?-?((?:\S+ ){0,2}\S+?) (?:ועד|עד|ל)-? ?ה?-?((?:\S+ ){0,2}?\S+?)( (?:ביומן|ליומן))?""")

    /** Minutes since midnight. */
    private fun number(hour: String, now: LocalDateTime): Int? {
        val day = now.truncatedTo(ChronoUnit.DAYS)
        return (saidTime((if (hour.any { it in 'א'..'ת' }) "ב" else "at ") + hour, day) ?: saidTime(hour, day))?.takeIf { !it.onlyDay }?.time?.let { it.hour * 60 + it.minute }
    }
}
