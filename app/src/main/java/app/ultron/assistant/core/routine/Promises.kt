package app.ultron.assistant.core.routine

import java.time.LocalDateTime
import java.time.LocalTime

/** "I'll call Mom later": [what] to be reminded of, and when. */
data class SaidPromise(val what: String, val time: LocalDateTime)

/** Finds what the user promised in a sentence said to Ultron. Only that sentence is read, and nothing of other people. */
object Promises {
    private val ENGLISH = Regex("""^(?:ok(?:ay)?,? |so |and |maybe )?(?:i'?ll|i will|i need to|i have to|i must|i should|i got to|i gotta|i'?m going to|i'?m gonna) (?!not\b|be\b|think\b|see\b|never\b)(.+)$""", RegexOption.IGNORE_CASE)
    private val HEBREW_TO = Regex("""^(?:אוקיי,? |טוב,? |אז )?(?:אני )?(?:צריך|צריכה|חייב|חייבת|אצטרך) (ל\S+.*)$""")
    private val HEBREW_WILL = Regex("""^(?:אוקיי,? |טוב,? |אז )?(?:אני |כבר )?(א\S+)(.*)$""")
    /** Only verbs that are really something to do. "I" also begins with this letter. */
    private val VERBS = mapOf(
        "אתקשר" to "להתקשר", "אשלח" to "לשלוח", "אכתוב" to "לכתוב", "אקנה" to "לקנות", "אעשה" to "לעשות", "אחזור" to "לחזור", "אבדוק" to "לבדוק", "אביא" to "להביא",
        "אקח" to "לקחת", "אלך" to "ללכת", "אסדר" to "לסדר", "אנקה" to "לנקות", "אשלם" to "לשלם", "אגיד" to "להגיד", "אענה" to "לענות", "אסיים" to "לסיים", "אכין" to "להכין",
        "אזמין" to "להזמין", "אתאמן" to "להתאמן", "אלמד" to "ללמוד", "אקרא" to "לקרוא", "אתקן" to "לתקן", "אדבר" to "לדבר", "אחזיר" to "להחזיר", "אוציא" to "להוציא",
        "אשים" to "לשים", "אכבס" to "לכבס", "אבשל" to "לבשל", "אטפל" to "לטפל", "אעביר" to "להעביר", "אדפיס" to "להדפיס", "אשטוף" to "לשטוף", "אזכיר" to "להזכיר",
    )
    private enum class Part(val words: Regex) {
        TOMORROW_EVENING(Regex("""\btomorrow (?:evening|night)\b|(?<![א-ת])מחר בערב(?![א-ת])""", RegexOption.IGNORE_CASE)),
        TOMORROW(Regex("""\btomorrow(?: morning)?\b|(?<![א-ת])מחר(?: בבוקר)?(?![א-ת])""", RegexOption.IGNORE_CASE)),
        EVENING(Regex("""\b(?:tonight|this evening|in the evening)\b|(?<![א-ת])(?:הערב|בערב|הלילה)(?![א-ת])""", RegexOption.IGNORE_CASE)),
        AFTERNOON(Regex("""\b(?:this afternoon|in the afternoon)\b|(?<![א-ת])(?:אחר הצהריים|אחרי הצהריים|אחה"צ)(?![א-ת])""", RegexOption.IGNORE_CASE)),
        LATER(Regex("""\b(?:later(?: today)?|afterwards|in a bit|after that)\b|(?<![א-ת])(?:אחר כך|אחרי זה|יותר מאוחר|מאוחר יותר|בהמשך|עוד מעט)(?![א-ת])""", RegexOption.IGNORE_CASE)),
        TODAY(Regex("""\btoday\b|(?<![א-ת])היום(?![א-ת])""", RegexOption.IGNORE_CASE)),
    }

    fun read(said: String, now: LocalDateTime): SaidPromise? {
        val text = said.trim().trimEnd('.', '!').replace('’', '\'')
        if (text.length > 160 || '?' in text) return null
        val what = ENGLISH.find(text)?.groupValues?.get(1) ?: HEBREW_TO.find(text)?.groupValues?.get(1)
            ?: HEBREW_WILL.find(text)?.let { found -> VERBS[found.groupValues[1]]?.let { it + found.groupValues[2] } } ?: return null
        val part = Part.entries.find { it.words.containsMatchIn(what) } ?: return null
        val clean = part.words.replaceFirst(what, "").replace(Regex("""\s+"""), " ").trim(' ', ',', '-')
        if (clean.split(' ').size < 2) return null
        return SaidPromise(clean, time(part, now))
    }

    private fun time(part: Part, now: LocalDateTime): LocalDateTime {
        val evening = now.toLocalDate().atTime(20, 0)
        val soon = now.plusMinutes(90).let { it.withMinute(if (it.minute < 30) 0 else 30).withSecond(0).withNano(0) }.let { if (it > now.plusMinutes(20)) it else it.plusMinutes(30) }
        val late = now.toLocalTime() >= LocalTime.of(21, 30)
        val morning = now.toLocalDate().plusDays(1).atTime(9, 0)
        return when (part) {
            Part.TOMORROW_EVENING -> evening.plusDays(1)
            Part.TOMORROW -> morning
            Part.AFTERNOON -> now.toLocalDate().atTime(16, 0).takeIf { it > now.plusMinutes(10) } ?: soon
            Part.EVENING, Part.LATER, Part.TODAY -> if (evening > now.plusMinutes(30)) evening else if (late) morning else soon
        }
    }
}
