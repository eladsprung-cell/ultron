package app.ultron.assistant.core.persona

/** Letters on both sides are not part of the word. \b does not fit Hebrew on every Android version. */
private fun wordsOf(pattern: String) = Regex("""(?<![\p{L}\p{N}_])(?:$pattern)(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE)

/** Curses, also the way recognizers hide them with stars. */
object Curses {
    private const val ENGLISH = """(?:mother)?f(?:uck|\*{2,3}|\*ck|u\*k)(?:ing|in|ed|er|\*{1,3}|k)?|f\*{2,}|(?:bull)?sh(?:it|\*t|\*{2})(?:ty)?|s\*{3}|(?:god)?damn(?:ed|it)?|(?:dumb)?a(?:ss|\*\*)(?:hole)?|bitch(?:es)?|b\*{4}|bastards?|crap(?:py)?"""
    private const val HEBREW = """ה?מזדיי[ןנ](?:ת|ים)?|ה?מזוי[ןנ](?:ת|ים)?|כוס\s?א?[מע]+א?ק|פאק(?:ינג)?|שיט|לעזאזל|ל?עזאזל|בן\s?זונה|בת\s?זונה|חרא"""
    private val ANY = wordsOf("$ENGLISH|$HEBREW")

    /** Words that only add emphasis, so a command means the same without them. */
    private val EMPHASIS = wordsOf("(?:god)?(?:damn|fuck|screw) it|$ENGLISH|(?:what|who|where|when|how|why)(?= (?:the hell|the fuck))|(?:the|in) (?:hell|fuck)|freaking|frigging|friggin|bloody|$HEBREW")
    private val QUESTION_AND_CURSE = Regex("""\b(what|who|where|when|how|why)(?:'s|s)? (?:the|in the) (?:hell|fuck|f\*+)\b""", RegexOption.IGNORE_CASE)

    fun has(text: String) = ANY.containsMatchIn(text)

    /** The command without its curses. */
    fun withoutEmphasis(text: String): String {
        if (!EMPHASIS.containsMatchIn(text)) return text
        return EMPHASIS.replace(QUESTION_AND_CURSE.replace(text) { it.groupValues[1] }) { "" }.tidy()
    }

    /** For what Ultron says or writes when curses are not allowed. */
    fun clean(text: String) = if (has(text)) ANY.replace(text, "").tidy(trim = false) else text

    private val INSULT = Regex(
        """^(?:(?:hey |ultron,? |oh |just )*(?:f(?:[$*#@_-]\S*|uc?k\w*|c?k)|screw|damn) (?:you|off|u)|(?:ultron,? )?(?:you|you're|youre|you are|u r) (?:are )?(?:a |an |so |such a |f\S*ing )*(?:idiot|stupid|dumb|useless|moron|garbage|trash|piece of \S+|\S*shit\S*|bitch|asshole|suck|annoying)|shut up|""" +
            """(?:אולטרון,? )?(?:לך|לכי) (?:תזדיין|תזדייני|לעזאזל|לכל הרוחות)|(?:אולטרון,? )?(?:אתה|את|איזה|יא|יה) (?:כזה |כזאת |ממש |סתם )?(?:אידיוט|אידיוטית|מטומטם|מטומטמת|טמבל|טמבלית|דפוק|דפוקה|חרא|גרוע|גרועה|מעצבן|מעצבנת|זבל|אפס)|סתום|סתמי|(?:סתום|סתמי) (?:את )?ה?פה)(?: ultron| אולטרון)?[\s.!,]*$""",
        RegexOption.IGNORE_CASE,
    )
    fun isInsult(text: String) = INSULT.containsMatchIn(text.trim())
}

/** Everyday words, turned into the ones that the commands know. */
object Slang {
    private val WORDS = listOf(
        "gimme" to "give me", "lemme" to "let me", "wanna" to "want to", "gonna" to "going to", "gotta" to "have to", "hit me (?:up )?with" to "give me",
        "yo|dude|bro|bruh|man|mate|homie" to "", "real quick|quickly|asap" to "", "pls|plz" to "please", "tmrw|tmr|tomoz" to "tomorrow", "mins" to "minutes", "secs" to "seconds",
        "kill the (?=lights?|music|volume|alarm|timer)" to "turn off the ",
        // Sounds of thinking, which the recognizer writes down.
        "u+m+|u+h+|e+r+m|h+m+|אה+|אמ+|המ+|הממ+" to "",
        "remember to remind me|make sure to remind me" to "remind me", "(?:אל תשכח|אל תשכחי|תזכור|תזכרי|תדאג|תדאגי|אתה יכול|את יכולה|אפשר) להזכיר לי|שלא אשכח" to "תזכיר לי", "(?:תדאג|תדאגי) ש(?:אקום|אתעורר)" to "תעיר אותי",
        "אחי|אחותי|גבר|נשמה|כפרה|כפרה עליך|מלך|יא מלך|יאללה|יאללה נו|נו|סבבה|אחלה|בקטנה|שנייה" to "", "פליז|בבקשה ממך" to "בבקשה", "דק" to "דקות",
        "זרוק לי|זרקי לי|תזרוק לי|תזרקי לי|תביא לי|תביאי לי|תן לי|תני לי" to "תגיד לי",
    ).map { (from, to) -> wordsOf(from).let { if (from.startsWith("kill")) Regex("""\bkill the (?=lights?|music|volume|alarm|timer)""", RegexOption.IGNORE_CASE) else it } to to }

    /** "Soon" has no exact time. A guess is fine only because the answer always says the time that was chosen. */
    private val REMIND = Regex("""remind|reminder|תזכיר|תזכירי|תזכורת|להזכיר|הזכר""", RegexOption.IGNORE_CASE)
    private val UNCLEAR = listOf(
        "in a (?:sec|second|moment|minute)|right away" to "in 5 minutes", "in a (?:bit|little while|while)|soon|shortly" to "in 10 minutes", "later on|later|in a few hours" to "in 2 hours",
        "עוד (?:רגע|שנייה|דקה)|בעוד רגע" to "עוד 5 דקות", "תכף|תיכף|עוד מעט|בקרוב|עוד כמה דקות|ממש עוד מעט" to "עוד 10 דקות", "אחר כך|אחרי זה|מאוחר יותר|יותר מאוחר|עוד כמה שעות" to "עוד שעתיים",
    ).map { (from, to) -> wordsOf(from) to to }

    fun plain(text: String): String {
        var new = text
        if (REMIND.containsMatchIn(new)) UNCLEAR.forEach { (from, to) -> new = from.replace(new, to) }
        WORDS.forEach { (from, to) -> new = from.replace(new, to) }
        return if (new == text) text else new.tidy()
    }
}

private fun String.tidy(trim: Boolean = true) = replace(Regex(""" {2,}"""), " ").replace(Regex(""" +([,.!?])"""), "$1").let { if (trim) it.trim(' ', ',') else it }

/** Signs that a person is in trouble. Then no jokes. Better once too often than once too few. */
object Distress {
    private val SIGNS = Regex(
        """\b(?:kill(?:ing)? myself|suicid\w*|want to die|end my life|hurt(?:ing)? myself|self.?harm|(?:i'm|im|i am) (?:hurt|bleeding|scared|afraid|in danger|so sad|really sad|depressed|crying|not ok|not okay|having a panic)|panic attack|heart attack|can'?t breathe|call an ambulance|need (?:an ambulance|the police)|someone (?:broke in|is following me)|(?:mom|mother|dad|father|wife|husband|son|daughter|friend|dog|cat|grandma|grandpa) (?:just )?(?:died|passed away)|got fired|(?:broke|break) up with me)\b""" +
            """|להתאבד|למות(?! מצחוק| על )|לפגוע בעצמי|נפצעתי|אני (?:מדמם|מדממת|פצוע|פצועה|מפחד|מפחדת|בסכנה|בדיכאון|בוכה|עצוב|עצובה|שבור|שבורה|לא בסדר|לא נושם|לא נושמת)|קשה לי (?:מאוד|נורא|לנשום)|עצוב לי|רע לי|התקף (?:חרדה|לב|פאניקה)|צריך אמבולנס|צריכה אמבולנס|תזמין אמבולנס|תזמיני אמבולנס|תאונה|(?:נפטר|נפטרה)|פיטרו אותי|נפרד ממני|נפרדה ממני|מישהו (?:פרץ|עוקב)""",
        RegexOption.IGNORE_CASE,
    )
    fun seen(text: String) = SIGNS.containsMatchIn(text)
}
