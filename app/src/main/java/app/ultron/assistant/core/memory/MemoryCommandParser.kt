package app.ultron.assistant.core.memory

import app.ultron.assistant.core.action.ActionCall

/** Understands memory requests on the phone, so they work with no internet and stay private. */
object MemoryCommandParser {
    private const val START_EN = """^(?:hey |hi )?(?:ultron[,!]? )?(?:please )?"""
    private const val START_HE = """^(?:היי |הי )?(?:אולטרון[,!]? )?(?:בבקשה )?"""

    private val remember = listOf(
        Regex(START_EN + """remember(?: that|:|,)? (?!(?:this(?: (?:screen|page|site|web ?site|post|place|link|product|restaurant))?|the screen|what(?:'?s| is) on (?:the|my) screen)(?: (?:for me|for later|please|with (?:a )?(?:picture|screenshot|photo)))?$|when\b|the time\b|how\b|what\b|who\b|where\b|why\b)(.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_HE + """(?:תזכור|תזכרי|תזכרו|זכור|זכרי|זכרו)(?: בבקשה)?[:,]? (?!(?:את )?(?:זה|זאת|מה ש(?:יש )?על המסך|(?:המסך|הדף|האתר|הפוסט|המקום|הקישור|המוצר)(?: הזה)?)(?: בשבילי| לאחר כך| לי| בבקשה| עם (?:תמונה|צילום מסך))?$|מתי |איך |מי |מה |איפה |למה )(.+)$"""),
        // "Write down that ..." is something to remember. "Write down milk" is for the shopping list.
        Regex(START_EN + """(?:write down|make a note|note|take a note) that (.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """(?:write|make|take|add) (?:me )?a note[:,]? (?:to |about |that )?(.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """(?:keep in mind|bear in mind|don['’]?t forget) that (.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """(?:new note|note to self|note:|(?:create|start|save) a (?:new )?note)[:,]? (?:to |that )?(.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_HE + """(?:תשמור|תשמרי|שמור|שמרי|אל תשכח|אל תשכחי)(?: לי)? (ש(?:ה\p{L}+|אני|אנחנו|יש|אין|הוא|היא|הם) .+)$"""),
        Regex(START_HE + """(?:פתק חדש|(?:תיצור|תיצרי|צור|צרי|תשמור|תשמרי|שמור|תפתח|תפתחי|פתח|תעשה|תעשי)(?: לי)? פתק(?: חדש)?)[:,]? (?!חדש$)(.+)$"""),
        Regex(START_HE + """(?:תרשום|תרשמי|רשום|רשמי|תכתוב|תכתבי|כתוב|כתבי)(?: לי| לעצמי)? (ש(?:ה\p{L}+|אני|אנחנו|יש|אין|צריך|צריכה|הוא|היא|הם) .+)$"""),
        Regex(START_HE + """(?:תרשום|תרשמי|רשום|רשמי|תכתוב|תכתבי|כתוב|כתבי|תוסיף|תוסיפי)(?: לי)? (?:פתק|הערה)[:,]? (?:ש(?=ה|אני |יש |אין |צריך ))?(.+)$"""),
    )
    private val recall = listOf(
        Regex(START_EN + """what (?:do|can) you remember(?: (?:about|of) (.+))?$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """(?:show(?: me)?|read(?: me)?|what are|open) my notes()$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """what did i write down()$""", RegexOption.IGNORE_CASE),
        Regex(START_HE + """(?:מה (?:רשמתי|כתבתי לעצמי)|(?:תראה|תראי|תקרא|תקראי)(?: לי)?(?: את)? הפתקים(?: שלי)?)()$"""),
        Regex(START_EN + """what do you know about me()$""", RegexOption.IGNORE_CASE),
        Regex(START_HE + """מה (?:את |אתה )(?:יודע|יודעת) (?:עלי|עליי)()$"""),
        Regex(START_HE + """מה (?:את |אתה )?(?:זוכר|זוכרת)(?: (?:על|לגבי) (.+)|(?: עלי| עליי))?$"""),
    )
    private val forget = listOf(
        Regex(START_EN + """forget (?:that|it|this|about it)()$""", RegexOption.IGNORE_CASE),
        Regex(START_EN + """forget (?:about |that |what i said about )?(.+)$""", RegexOption.IGNORE_CASE),
        Regex(START_HE + """(?:תשכח|תשכחי|תשכחו|שכח|שכחי)(?: מזה| את זה| מה שאמרתי)?()$"""),
        Regex(START_HE + """(?:תשכח|תשכחי|תשכחו|שכח|שכחי) (?:את |מ|ש)?(.+)$"""),
    )

    private val REMIND = Regex("""\bremember to remind me\b|(?:תזכור|תזכרי) להזכיר לי""", RegexOption.IGNORE_CASE)

    fun parse(input: String): ActionCall? {
        val text = input.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
        // "Remember to remind me to call dad" is a reminder.
        if (REMIND.containsMatchIn(text)) return null
        match(remember, text)?.let { return ActionCall("memory_remember", mapOf("text" to withoutThat(it))) }
        match(recall, text)?.let { return ActionCall("memory_list", query(it)) }
        match(forget, text)?.let { return ActionCall("memory_forget", query(it)) }
        return null
    }

    private fun match(patterns: List<Regex>, text: String) =
        patterns.firstNotNullOfOrNull { it.matchEntire(text) }?.groupValues?.get(1)

    private fun query(text: String) = if (text.isBlank()) emptyMap() else mapOf("query" to text)

    /** "שהמפתח במגירה" means "that the key is in the drawer". Keep only the fact. */
    private fun withoutThat(text: String): String {
        val first = text.substringBefore(' ')
        val isThat = first.length > 2 && first.startsWith("ש") && WORDS_WITH_SHIN.none { first.startsWith(it) }
        return if (isThat) text.drop(1) else text
    }

    /** Common words whose own first letter is ש. */
    private val WORDS_WITH_SHIN = listOf(
        "שולח", "שמל", "שעו", "שעה", "שלום", "שלומ", "שבת", "שבוע", "שנה", "שנת", "שיר", "שיע", "שער", "שמן", "שקל",
        "שתי", "שני", "שלוש", "שבע", "שמונ", "שרה", "שרון", "שקי", "שכר", "שכן", "שכנ", "שיח", "שדה", "שוק", "שטי",
        "שירו", "שם", "שמי", "שמו", "שמה", "שמות", "שמשון", "שאול", "שלמה", "שחר", "שקד", "שגיא", "שמעון", "שניצ",
    )
}
