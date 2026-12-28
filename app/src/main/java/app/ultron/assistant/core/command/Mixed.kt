package app.ultron.assistant.core.command

/** "set שעון מעורר לשבע" and "תשים timer ל-5 דקות": many people mix the two languages in one command. */
internal object Mixed {
    private val HEBREW = Regex("[א-ת]")
    private val LATIN = Regex("[A-Za-z]")
    private fun word(text: String) = Regex("""(?<![\p{L}\d])(?:$text)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)

    /** The English beginning of a command. The words after it are Hebrew. */
    private val STARTS = listOf(
        "(?:please )?(?:turn|switch) on" to "תדליק את", "(?:please )?(?:turn|switch) off" to "תכבה את", "(?:please )?set" to "תשים", "(?:please )?remind me(?: to)?" to "תזכיר לי",
        "(?:please )?play" to "תנגן", "(?:please )?open" to "תפתח את", "(?:please )?start" to "תפעיל", "(?:please )?add" to "תוסיף", "(?:please )?wake me(?: up)?" to "תעיר אותי",
    ).map { (english, hebrew) -> Regex("""^\s*$english\s+(?=[^A-Za-z]*[א-ת])""", RegexOption.IGNORE_CASE) to "$hebrew " }

    /** English things in a Hebrew command. Only words that are no name of a song or of a person. */
    private val THINGS = listOf(
        "timer" to "טיימר", "alarm(?: clock)?" to "שעון מעורר", "reminder" to "תזכורת", "flash ?light" to "פנס", "screen ?shot" to "צילום מסך", "volume" to "עוצמה",
        "settings" to "הגדרות", "stop ?watch" to "סטופר", "shopping list" to "רשימת הקניות", "minutes?" to "דקות", "seconds?" to "שניות", "hours?" to "שעות", "tomorrow" to "מחר",
    ).map { (english, hebrew) -> word(english) to hebrew }

    /** All in Hebrew, or null when the sentence is in one language or nothing in it is known. */
    fun hebrew(text: String): String? {
        if (!HEBREW.containsMatchIn(text) || !LATIN.containsMatchIn(text)) return null
        val started = STARTS.firstNotNullOfOrNull { (start, hebrew) -> start.find(text)?.let { hebrew + text.substring(it.range.last + 1) } } ?: text
        // "ה-settings" and "ל timer": the letter belongs to the word after it.
        val whole = started.replace(Regex("""(?<![\p{L}\d])([בלהומ])[- ]?(?=[A-Za-z])"""), "$1־")
        val new = THINGS.fold(whole) { said, (english, hebrew) -> said.replace(english, hebrew) }.replace("־", "").replace(Regex("(?<!\\p{L})את ה?את(?!\\p{L})"), "את")
        return new.takeIf { it != text }
    }
}
