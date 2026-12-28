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

    /** Minutes since midnight. */
    private fun number(hour: String, now: LocalDateTime): Int? {
        val day = now.truncatedTo(ChronoUnit.DAYS)
        return (saidTime((if (hour.any { it in 'א'..'ת' }) "ב" else "at ") + hour, day) ?: saidTime(hour, day))?.takeIf { !it.onlyDay }?.time?.let { it.hour * 60 + it.minute }
    }
}
