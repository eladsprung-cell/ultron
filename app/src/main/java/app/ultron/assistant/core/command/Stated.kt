package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime

/**
 * "I have a dentist appointment on Tuesday at 4:30" is worth keeping, so Ultron asks whether to add it to the calendar.
 * With "add it to my calendar" after it nothing has to be asked.
 */
internal object Stated {
    private val ADD = Regex("""^(.+?)[\s,.]+(?:(?:ו|אז|and|so|please|בבקשה) ?)*(?:(?:תכניס|תכניסי|תוסיף|תוסיפי|תרשום|תרשמי|תשים|תשימי|תכתוב|תכתבי|תשמור|תשמרי)(?: לי)?(?: את זה| אותו| אותה)?(?: לי)? (?:ליומן|ביומן)|(?:add|put|save|write)(?: it| that| this)? (?:to|in|on) (?:my|the) calendar)$""", RegexOption.IGNORE_CASE)
    private val START = Regex("""^(?:יש לי|יש לנו|i have|i[’']ve got|we have|קבעתי|קבענו|i[’']?m (?:meeting|seeing)|we[’']?re meeting) """, RegexOption.IGNORE_CASE)
    private val MET = Regex("""^(?:קבעתי|קבענו) (?:פגישה )?(?=.*עם )|^(?:i[’']?m|we[’']?re) (?:meeting|seeing) (?:with )?""", RegexOption.IGNORE_CASE)
    private val KIND = Regex("""(?:^|\s)(?:תור|פגישה|פגישת|ישיבה|ישיבת|ראיון|טיסה|חתונה|מבחן|טסט|אירוע|מסיבה|מסיבת|בדיקה|בדיקת|טיפול|אימון|תספורת|ניתוח|הופעה)(?:\s|$)|\b(?:appointment|meeting|interview|flight|wedding|exam|test|party|haircut|check-?up|surgery|concert)\b""", RegexOption.IGNORE_CASE)
    private val MINE = Regex("""^ש?(?:יש לי|יש לנו|i have|i[’']ve got|we have) (?:an? )?""", RegexOption.IGNORE_CASE)
    private val SOON = Regex("""\b(?:soon|in a bit|later)\b|עוד מעט|בקרוב|אחר כך|מתישהו""", RegexOption.IGNORE_CASE)
    /** Nine o'clock is also what a reminder without an hour gets. */
    private val NINE = Regex("""\b0?9\b|תשע|nine""", RegexOption.IGNORE_CASE)

    fun read(text: String, reminder: (String) -> ActionCall?): ActionCall? {
        val said = text.trim().trimEnd('.', '!')
        val asked = ADD.matchEntire(said)?.groupValues?.get(1)
        val words = asked ?: said
        if (!START.containsMatchIn(words)) return null
        val hebrew = words.any { it in 'א'..'ת' }
        val what = MET.replace(words, if (hebrew) "יש לי פגישה " else "i have a meeting with ")
        if (asked == null && (!KIND.containsMatchIn(what) || SOON.containsMatchIn(what))) return null
        val found = reminder(if (hebrew) "תזכיר לי ש$what" else "remind me that $what")?.takeIf { it.id == "reminder_set" && "days" !in it.arguments } ?: return null
        val at = (found.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return null
        val whole = at.hour == 9 && at.minute == 0 && !NINE.containsMatchIn(words)
        // "I have a test on Sunday" alone is only talk. With an hour it is an appointment.
        if (whole && asked == null) return null
        val title = (found.arguments["text"] as? String)?.replace(MINE, "")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ActionCall("calendar_add", buildMap { put("title", title.replaceFirstChar(Char::uppercase)); put("time", if (whole) at.toLocalDate().toString() else at.toString()); if (asked == null) put("stated", true) })
    }
}
