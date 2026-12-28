package app.ultron.assistant.core.lists

import app.ultron.assistant.core.know.Handbook

/** What people buy. Only for reading short sentences, such as "אין חלב" and "milk eggs and bread". */
internal object Groceries {
    private val WORDS = setOf("לחם", "ביצים", "ירקות", "פירות", "עגבניות", "מלפפונים", "בננות", "תפוחים", "גבינה", "גבינה צהובה", "קוטג", "קוטג'", "חומוס", "קמח", "סוכר", "מלח", "שמן", "קפה", "תה", "מים", "בשר", "עוף", "פיתות", "לחמניות", "חטיפים", "eggs", "fruit", "vegetables", "tomatoes", "bananas", "apples", "sugar", "flour", "salt", "oil", "coffee", "tea", "meat", "snacks", "נייר טואלט", "מגבונים", "חיתולים", "סבון", "שמפו", "אבקת כביסה", "משחת שיניים", "שקיות זבל", "bread", "toilet paper", "wipes", "diapers", "soap", "shampoo", "toothpaste", "detergent", "trash bags", "בצל", "שום", "תפוזים", "לימונים", "לימון", "אבוקדו", "יוגורט", "שמנת", "חמאה", "פסטה", "אורז", "טונה", "קורנפלקס", "שוקולד", "גלידה", "בירה", "יין", "onions", "onion", "garlic", "lemons", "yogurt", "butter", "pasta", "rice", "tuna", "cereal", "chocolate", "beer", "wine", "cheese", "milk", "חלב")

    fun has(item: String): Boolean = item.trim().lowercase().removePrefix("ה").let { it in WORDS || Handbook.food(it) != null }

    /** "חלב ביצים ולחם": nobody says the comma. Two foods alone can be one thing, such as "שוקולד חלב", so this needs a list that already has an "and". */
    fun apart(parts: List<String>): List<String> = if (parts.size < 2) parts else parts.flatMap { part ->
        if (has(part)) return@flatMap listOf(part)
        // "שתי ביצים" is one item: a number belongs to the food after it.
        val items = mutableListOf<String>(); var count = ""
        for (word in part.split(' ').filter { it.isNotBlank() }) when {
            count.isEmpty() && (word.all(Char::isDigit) || word.lowercase() in COUNTS) -> count = word
            has(word) -> { items += if (count.isEmpty()) word else "$count $word"; count = "" }
            else -> return@flatMap listOf(part)
        }
        if (count.isEmpty() && items.size in 2..8) items else listOf(part)
    }

    private val COUNTS = "two three four five six seven eight nine ten שני שתי שלושה שלוש ארבעה ארבע חמישה חמש שישה שש שבעה שבע שמונה תשעה תשע עשרה עשר".split(' ').toSet()
}
