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
