package app.ultron.assistant.core.command

/**
 * People say one request in many Hebrew forms: "אתה יכול לשים לי", "אני צריך", "תעזור לי ל", "תעשה". The phrase files have the usual
 * form, and this turns the others into it. It is used only when the sentence was not understood as it was said.
 */
internal object Plainer {
    /** "לשים" is "תשים". */
    private val DO = mapOf(
        "לשים" to "תשים", "לקבוע" to "תקבע", "להגדיר" to "תגדיר", "לכוון" to "תכוון", "להפעיל" to "תפעיל", "להדליק" to "תדליק", "לכבות" to "תכבה", "לבטל" to "תבטל", "למחוק" to "תמחק",
        "להעיר" to "תעיר", "להזכיר" to "תזכיר", "להוסיף" to "תוסיף", "להוריד" to "תוריד", "להעלות" to "תעלה", "להגביר" to "תגביר", "להנמיך" to "תנמיך", "להחליש" to "תחליש", "להשתיק" to "תשתיק",
        "לפתוח" to "תפתח", "לסגור" to "תסגור", "לנעול" to "תנעל", "לנגן" to "תנגן", "לעצור" to "תעצור", "להעביר" to "תעביר", "להתקשר" to "תתקשר", "לחייג" to "תחייג", "לשלוח" to "תשלח", "לכתוב" to "תכתוב",
        "להגיד" to "תגיד", "לומר" to "תגיד", "להקריא" to "תקריא", "לקרוא" to "תקרא", "להראות" to "תראה", "לתרגם" to "תתרגם", "לנווט" to "תנווט", "לחפש" to "תחפש", "למצוא" to "תמצא", "לצלם" to "תצלם",
        "להקליט" to "תקליט", "לבדוק" to "תבדוק", "לספור" to "תספור", "למדוד" to "תמדוד",
    )
    private val HELP = Regex("""^(?:תעזור|תעזרי|עזור|עזרי)\s+לי\s+(?=ל\p{L})|^(?:אני\s+)?(?:רוצה|צריך|צריכה|מבקש|מבקשת)\s+(?:ממך\s+)?(?:ש(?=ת\p{L})|(?=ל\p{L}))|^(?:אתה|את)\s+(?:יכול|יכולה|מוכן|מוכנה)\s+(?=ל\p{L})|^(?:בא\s+לי\s+)(?=ל\p{L})""")
    private const val CLOCKS = """שעון\s+ה?מעורר|השעון\s+ה?מעורר|השכמה|טיימר|הטיימר"""
    /** "I need an alarm for 7", "make an alarm", "turn on the alarm". */
    private val WANT = Regex("""^(?:אני\s+)?(?:רוצה|צריך|צריכה|מבקש|מבקשת|תן\s+לי|תני\s+לי|תביא\s+לי|תביאי\s+לי)\s+(?=(?:$CLOCKS)(?:\s|$))""")
    private val MAKE = Regex("""^(?:תעשה|תעשי|עשה|עשי|תערוך|תערכי|ערוך|ערכי|תיצור|תיצרי|צור|צרי|תדליק|תדליקי|הדלק|הדליקי|תסדר|תסדרי|סדר|סדרי|תכין|תכיני|תוסיף|תוסיפי|הוסף|הוסיפי|תפעיל|תפעילי|הפעל|הפעילי)\s+(לי\s+)?(?:את\s+)?(?=(?:$CLOCKS)(?:\s|$))""")
    private val DIAL = Regex("""^(תחייג|תחייגי|חייג|חייגי|תתקשר|תתקשרי|התקשר|התקשרי) (?=[+*\d][\d -]{2,}$)(.+)$""")
    /** "0700" is an hour only for an alarm. */
    private val ALARM = Regex("""שעון\s+ה?מעורר|השכמה|ת?העיר|תעיר|alarm|wake""", RegexOption.IGNORE_CASE)
    private val ARMY = Regex("""(?<!\d)([01]\d|2[0-3])([0-5]\d)(?!\d)""")
    private val CLOCK = Regex("""(?:^|\s)(?:$CLOCKS)(?:\s|$)""")

    /** An alarm clock or a timer is never a lamp. */
    fun isClock(text: String) = CLOCK.containsMatchIn(text)

    /** Every way to say "make": "קבע", "הגדר", "תזמן", "תן". */
    private val MAKERS = listOf(
        "שים", "שימי", "תשים", "תשימי", "כוון", "כווני", "תכוון", "תכווני", "קבע", "קבעי", "תקבע", "תקבעי", "הפעל", "הפעילי", "תפעיל", "תפעילי", "עשה", "עשי", "תעשה", "תעשי", "צור", "צרי", "תיצור", "תיצרי", "תצור", "תצרי",
        "הוסף", "הוסיפי", "תוסיף", "תוסיפי", "הדלק", "הדליקי", "תדליק", "תדליקי", "פתח", "פתחי", "תפתח", "תפתחי", "הגדר", "הגדירי", "תגדיר", "תגדירי", "תזמן", "תזמני", "התחל", "התחילי", "תתחיל", "תתחילי", "הרץ", "הריצי", "תריץ", "תריצי",
        "תן", "תני", "הבא", "הביאי", "תביא", "תביאי", "רשום", "רשמי", "תרשום", "תרשמי", "העמד", "העמידי", "תעמיד", "תעמידי", "סדר", "סדרי", "תסדר", "תסדרי", "תכין", "תכיני",
        "ליצור", "לתזמן", "להתחיל", "להריץ", "לתת", "להביא", "לרשום", "להעמיד", "לסדר", "להכין", "לעשות",
    ).plus(DO.filterValues { it in setOf("תשים", "תקבע", "תגדיר", "תכוון", "תפעיל", "תדליק", "תוסיף", "תפתח") }.keys).joinToString("|")
    private val ENDERS = listOf(
        "בטל", "בטלי", "תבטל", "תבטלי", "לבטל", "מחק", "מחקי", "תמחק", "תמחקי", "למחוק", "כבה", "כבי", "תכבה", "תכבי", "לכבות", "הסר", "הסירי", "תסיר", "תסירי", "להסיר", "הורד", "הורידי", "תוריד", "תורידי", "להוריד",
    ).joinToString("|")
    private const val HOUR_WORDS = """אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|\d{1,2}(?::\d\d)?"""
    private val NEW_CLOCK = Regex("""^(?:$MAKERS)\s+(?:לי\s+)?(?:את\s+)?ה?(שעון\s+ה?מעורר|שעון|התראה|אזעקה|השכמה|טיימר|תזכורת)(?:\s+(?:חדש|חדשה|אחד|אחת))?\s+(.+)$""")
    private val OLD_CLOCK = Regex("""^(?:$ENDERS)\s+(?:לי\s+)?(?:את\s+)?ה?(שעון\s+ה?מעורר|שעון|התראה|אזעקה|השכמה|מעורר)(?:\s+(.+))?$""")
    private val DAY_FIRST = Regex("""^ל?(מחר|מחרתיים|היום|הערב)\s+(?:ל|ב|לשעה\s+|בשעה\s+)(?=\S)(.+)$""")
    private val OF_TOMORROW = Regex("""^(?:של\s+|ל|ב)?מחר(?:\s+בבוקר)?$""")
    private val OF = Regex("""^(?:של\s+(?:ה?שעה\s+)?|לשעה\s+|בשעה\s+|ל-?\s?|ב-?\s?)""")

    private val NEW_EN = Regex(
        """^(?:set|start|create|make|put|add|give|get|schedule|turn on|switch on|enable|begin|run|open|i need|i want|i would like|i[’']?d like|i want to have)\s+(?:me\s+|up\s+|on\s+)*(?:a\s+|an\s+|the\s+|my\s+|another\s+|one more\s+)?(?:new\s+)?""" +
            """(alarm clock|alarm|wake[- ]?up call|wake[- ]?up alarm|timer|reminder)\s+(.+)$""", RegexOption.IGNORE_CASE,
    )
    private val OLD_EN = Regex("""^(cancel|delete|remove|clear|turn off|switch off|shut off|get rid of|disable|kill|stop)\s+(?:the\s+|my\s+|an?\s+)?(alarm clock|alarm|wake[- ]?up call|wake[- ]?up alarm)(?:\s+(.+))?$""", RegexOption.IGNORE_CASE)
    private val OF_TOMORROW_EN = Regex("""^(?:for |of |set for )?tomorrow(?:s| morning)?$""", RegexOption.IGNORE_CASE)
    private val FROM_NOW = Regex("""^(?:for |in )?(.+) from(?: now)?$""", RegexOption.IGNORE_CASE)

    /** "The eggs for 5 minutes". */
    private val THING_FIRST = Regex("""^(?:the )?((?!(?:an?|one|two|three|four|five|six|seven|eight|nine|ten|half|\d+)\b)[a-z][a-z ]*?) for (.*\b(?:minutes?|seconds?|hours?|mins?|secs?)\b.*)$""", RegexOption.IGNORE_CASE)

    private fun english(said: String): String? {
        NEW_EN.matchEntire(said)?.destructured?.let { (thing, rest) ->
            if (Regex("""\b(?:to|on|in) (?:my|the) (?:.+ )?(?:list|calendar|notes)\b""", RegexOption.IGNORE_CASE).containsMatchIn(rest)) return null
            return when (thing.lowercase()) {
                "timer" -> rest.replace(Regex("""^(?:for|of|to|on|at)\s+""", RegexOption.IGNORE_CASE), "").let { time -> "set a timer for " + (THING_FIRST.matchEntire(time)?.let { "${it.groupValues[2]} for ${it.groupValues[1]}" } ?: time) }
                "reminder" -> "remind me " + rest.replace(Regex("""^for\s+(?=\d|(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|noon|midnight)\b)""", RegexOption.IGNORE_CASE), "at ").replace(Regex("""^for\s+""", RegexOption.IGNORE_CASE), "")
                else -> "set an alarm " + (FROM_NOW.matchEntire(rest)?.let { "in ${it.groupValues[1]}" } ?: rest)
            }
        }
        OLD_EN.matchEntire(said)?.destructured?.let { (end, _, rest) ->
            // "Stop the alarm" is about the one that is ringing.
            if (rest.isEmpty()) return if (end.lowercase() in setOf("stop", "kill")) "stop the alarm" else "cancel the alarm"
            return "cancel the alarm for " + if (OF_TOMORROW_EN.matches(rest)) "tomorrow" else rest.replace(Regex("""^(?:that is |thats )?(?:set )?(?:for|at|of)\s+""", RegexOption.IGNORE_CASE), "")
        }
        return null
    }

    /**
     * "קבע התראה למחר בשבע", "תזמן לי טיימר חדש חמש דקות" and "תסיר שעון של שבע" in the usual form, or null when the sentence is not
     * about a clock or a reminder. It only counts when what comes out is really one of these.
     */
    fun clock(text: String): String? {
        val said = text.trim().trimEnd('.', '!', '?')
        if (said.firstOrNull()?.let { it in 'א'..'ת' } != true) return english(said)
        NEW_CLOCK.matchEntire(said)?.destructured?.let { (thing, rest) ->
            return when (thing) {
                "טיימר" -> "תשים טיימר $rest"
                "תזכורת" -> if (Regex("""(?:^|\s)(?:ל|מ|ב)(?:רשימ|קניות|יומן)""").containsMatchIn(rest)) null else "תזכיר לי " + rest
                    .replace(Regex("""^ל(?=(?:מחר|מחרתיים|היום|הערב)(?:\s|$))"""), "").replace(Regex("""^ל(?=יום\s)"""), "ב").replace(Regex("""^ל[- ]?(?=(?:$HOUR_WORDS)(?:\s|$))"""), "ב")
                else -> "תשים שעון מעורר " + rest.replace(Regex("""^לעוד\s"""), "בעוד ").replace(DAY_FIRST) { "ל${it.groupValues[1]} ב${it.groupValues[2]}" }
            }
        }
        OLD_CLOCK.matchEntire(said)?.destructured?.let { (thing, rest) ->
            // "תכבה את האזעקה" is the alarm system of the house.
            if (rest.isEmpty()) return if (thing == "אזעקה" || thing == "התראה") null else "תבטל את השעון המעורר"
            return "תבטל את השעון המעורר " + if (OF_TOMORROW.matches(rest)) "של מחר" else "של " + rest.replace(OF, "")
        }
        return null
    }

    /** The usual form of [text], or null when it already has it. */
    fun of(text: String): String? {
        var said = text.trim().replace(HELP, "")
        // "תחייג 0501234567".
        said = said.replace(DIAL) { "${it.groupValues[1]} ל${it.groupValues[2]}" }
        if (ALARM.containsMatchIn(said)) said = said.replace(ARMY) { "${it.groupValues[1]}:${it.groupValues[2]}" }
        val first = said.substringBefore(' ')
        DO[first]?.let { said = it + said.drop(first.length) }
        said = said.replace(WANT, "תשים ").replace(MAKE) { "תשים " + if (it.groupValues[1].isEmpty()) "" else "לי " }
            .replace(Regex("""(^|\s)את\s+(?:השעון|שעון)\s+מעורר(?=\s|$)"""), "$1את השעון המעורר")
        if (said.startsWith("תשים ")) said = said.replace(Regex("""השעון\s+המעורר"""), "שעון מעורר").replace("הטיימר", "טיימר")
        return said.takeIf { it != text.trim() }
    }
}
