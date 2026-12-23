package app.ultron.assistant.core.mind

import app.ultron.assistant.core.action.LocalizedText

/** What someone likes, found in the short sentences they asked Ultron to remember. */
object Likes {
    private val SAYS = listOf(
        Regex("""\b(?:likes?|loves?|enjoys?|is into|am into|is a fan of|am a fan of|collects?|is crazy about|am crazy about)\s+(?:to\s+)?(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bfavou?rite\s+[\p{L} ]{2,20}?\s+(?:is|are)\s+(.+)""", RegexOption.IGNORE_CASE),
        Regex("""(?<!\p{L})(?:אוהבת?|אוהבים|מתה? על|חולה על|אוספת?|מתלהבת? מ)\s*(?:את |ל)?(.+)"""),
        Regex("""(?<!\p{L})ה[\p{L}]+ (?:האהוב|האהובה|האהובים) (?:עליי|עלי|עליו|עליה|עליהם)\s*(?:הוא|היא|הם|זה)?\s*(.+)"""),
    )
    private val NOT = Regex("""\b(?:not|n't|never|hates?|dislikes?)\b|(?<!\p{L})(?:לא|שונאת?)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val MUSIC = Regex("""music|song|band|singer|artist|album|listen|playlist|מוזיקה|שירים|שיר|להקה|להקת|זמר|זמרת|לשמוע|אלבום""", RegexOption.IGNORE_CASE)

    fun of(memory: String): String? = if (NOT.containsMatchIn(memory)) null else SAYS.firstNotNullOfOrNull { it.find(memory) }?.groupValues?.get(1)?.substringBefore('.')?.trim(' ', '.', '!')?.takeIf { it.length in 2..40 }
    fun isMusic(memory: String) = MUSIC.containsMatchIn(memory)

    /** Memories that speak of one person. In Hebrew a name often has a letter in front: "לדני". */
    fun about(name: String, memories: List<String>): List<String> {
        val word = Regex("(?<!\\p{L})[ולבהמשכ]?${Regex.escape(name.trim())}(?!\\p{L})", RegexOption.IGNORE_CASE)
        return memories.filter { word.containsMatchIn(it) }
    }
}

/** Gift ideas that need no internet. General on purpose: they fit a hobby, not a shop. */
object Gifts {
    private class Row(words: String, val hebrew: List<String>, val english: List<String>) { val words = Regex(words, RegexOption.IGNORE_CASE) }
    private val ROWS = listOf(
        Row("cook|food|bak|kitchen|בישול|לבשל|אפייה|לאפות|אוכל|מטבח", listOf("ספר בישול", "תבלינים מיוחדים", "סדנת בישול"), listOf("a cookbook", "special spices", "a cooking workshop")),
        Row("coffee|tea\\b|קפה|תה(?!\\p{L})", listOf("ספל יפה", "פולי קפה או תה מיוחד", "מקינטה"), listOf("a nice mug", "special coffee beans or tea", "a moka pot")),
        Row("music|guitar|piano|song|band|מוזיקה|גיטרה|פסנתר|שירים|להקה|זמר", listOf("כרטיס להופעה", "תקליט", "אוזניות"), listOf("a concert ticket", "a vinyl record", "headphones")),
        Row("read|book|לקרוא|ספרים|קריאה", listOf("ספר חדש של סופר אהוב", "מנורת קריאה", "שובר לחנות ספרים"), listOf("a new book by a favourite author", "a reading lamp", "a bookshop voucher")),
        Row("run|sport|gym|football|basketball|soccer|bike|swim|ריצה|לרוץ|ספורט|כדורגל|כדורסל|אופניים|שחייה|כושר", listOf("בקבוק מים טוב", "תיק ספורט", "כרטיס למשחק"), listOf("a good water bottle", "a sports bag", "a ticket to a match")),
        Row("game|gaming|playstation|xbox|chess|משחק|פלייסטיישן|שחמט", listOf("משחק קופסה", "שובר לחנות משחקים", "שלט משחק"), listOf("a board game", "a game shop voucher", "a game controller")),
        Row("plant|garden|flower|צמח|גינה|גינון|פרחים", listOf("עציץ", "כלי גינון", "זרעים לגינת תבלינים"), listOf("a pot plant", "garden tools", "seeds for a herb garden")),
        Row("travel|hik|camp|trip|טיול|לטייל|נסיעות|קמפינג", listOf("תיק יום", "פנס ראש", "ספר מסלולים"), listOf("a day pack", "a headlamp", "a book of trails")),
        Row("art|draw|paint|craft|ציור|לצייר|יצירה|אמנות", listOf("ערכת צבעים", "מחברת סקיצות", "סדנת יצירה"), listOf("a paint set", "a sketchbook", "a craft workshop")),
        Row("dog|cat\\b|pet|כלב|חתול", listOf("צעצוע לחיית המחמד", "תמונה מודפסת של חיית המחמד", "קערת אוכל יפה"), listOf("a toy for the pet", "a printed picture of the pet", "a nice food bowl")),
        Row("photo|camera|צילום|מצלמה|לצלם", listOf("אלבום תמונות", "הדפסה גדולה של תמונה", "חצובה לטלפון"), listOf("a photo album", "a large photo print", "a phone tripod")),
        Row("tech|computer|gadget|phone|טכנולוגיה|מחשב|גאדג", listOf("מטען נייד", "רמקול קטן", "מעמד לטלפון"), listOf("a power bank", "a small speaker", "a phone stand")),
        Row("chocolate|sweet|שוקולד|מתוק", listOf("שוקולד בעבודת יד", "סדנת שוקולד", "סלסלת מתוקים"), listOf("handmade chocolate", "a chocolate workshop", "a basket of sweets")),
    )
    fun ideas(facts: List<String>): List<LocalizedText> = ROWS.filter { row -> facts.any { row.words.containsMatchIn(it) } }.flatMap { row -> row.hebrew.zip(row.english) { he, en -> LocalizedText(he, en) } }
        // One of every hobby first.
        .chunked(3).let { rows -> (0 until 3).flatMap { i -> rows.mapNotNull { it.getOrNull(i) } } }.take(5)
}
