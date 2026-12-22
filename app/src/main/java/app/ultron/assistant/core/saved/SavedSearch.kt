package app.ultron.assistant.core.saved

import app.ultron.assistant.core.names.NameMatcher
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Finds saved things by normal words, in both languages, without internet. */
object SavedSearch {
    enum class Part { LINK, ADDRESS, PHONE, DATE, PRICE }

    private val PARTS = mapOf(
        Part.LINK to setOf("link", "links", "site", "website", "url", "page", "לינק", "לינקים", "קישור", "קישורים", "אתר", "דף"),
        Part.ADDRESS to setOf("address", "addresses", "place", "location", "where", "כתובת", "כתובות", "מקום", "איפה", "מיקום"),
        Part.PHONE to setOf("phone", "number", "telephone", "טלפון", "מספר"),
        Part.DATE to setOf("date", "event", "when", "תאריך", "אירוע", "מתי"),
        Part.PRICE to setOf("price", "cost", "much", "product", "מחיר", "עלה", "עולה", "כמה", "מוצר"),
    )
    /** The same thing in both languages, for words that a saved screen often describes with another word. */
    private val SAME = listOf(
        setOf("restaurant", "restaurants", "cafe", "coffee", "bistro", "pizzeria", "bar", "grill", "kitchen", "food", "menu", "מסעדה", "מסעדת", "מסעדות", "קפה", "בית קפה", "ביסטרו", "פיצריה", "פיצה", "מטבח", "אוכל", "תפריט"),
        setOf("recipe", "recipes", "ingredients", "מתכון", "מתכונים", "מצרכים", "מרכיבים"),
        setOf("hotel", "hostel", "airbnb", "rooms", "מלון", "אכסניה", "צימר", "לינה"),
        setOf("movie", "film", "trailer", "סרט", "סרטים", "טריילר"), setOf("song", "music", "album", "שיר", "שירים", "מוזיקה", "אלבום"),
        setOf("video", "clip", "reel", "סרטון", "סרטונים", "וידאו"), setOf("article", "news", "post", "כתבה", "מאמר", "חדשות", "פוסט"),
        setOf("shoes", "sneakers", "נעליים", "נעלי"), setOf("doctor", "clinic", "dr", "רופא", "רופאה", "מרפאה", "דר"), setOf("book", "books", "ספר", "ספרים"),
        setOf("flight", "flights", "טיסה", "טיסות"), setOf("show", "concert", "tickets", "הופעה", "מופע", "כרטיסים"), setOf("apartment", "flat", "rent", "דירה", "דירות", "שכירות"),
        setOf("job", "hiring", "משרה", "דרושים", "עבודה"), setOf("store", "shop", "חנות"),
    )
    private val COMMON = setOf(
        "the", "a", "an", "that", "this", "those", "what", "was", "were", "is", "are", "i", "me", "my", "of", "from", "on", "in", "at", "to", "for", "about", "did", "it", "called", "name", "again", "sent", "saved", "save", "saw", "one", "thing", "and", "with",
        "מה", "היה", "הייתה", "היתה", "היו", "זה", "זאת", "זו", "ההוא", "ההיא", "ההם", "הזה", "הזאת", "את", "של", "שלי", "על", "אני", "שמרתי", "ששמרתי", "ראיתי", "שראיתי", "שלח", "ששלח", "שלחה", "ששלחה", "לי", "עם", "שם", "דבר", "ו", "איך", "קראו", "קוראים",
    )

    class Query(val words: List<String>, val part: Part?, val day: LocalDate?)

    fun read(text: String, today: LocalDate): Query {
        val all = text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        val day = when {
            all.any { it == "today" || it == "היום" } -> today
            all.any { it == "yesterday" || it == "אתמול" || it == "מאתמול" } -> today.minusDays(1)
            else -> null
        }
        val left = all.filter { it !in COMMON && it !in setOf("today", "yesterday", "היום", "אתמול", "מאתמול") }
        val part = PARTS.entries.firstOrNull { (_, names) -> left.any { bare(it, names) } }?.key
        return Query(left.filterNot { word -> part != null && bare(word, PARTS.getValue(part)) }, part, day)
    }

    /** Best first. Only what fits every kind of wish is returned, so "the link" never answers with something without a link. */
    fun find(text: String, items: List<SavedItem>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<SavedItem> {
        val query = read(text, today)
        val fits = items.filter { item ->
            (query.part == null || query.part.of(item) != null) && (query.day == null || Instant.ofEpochMilli(item.savedAt).atZone(zone).toLocalDate() == query.day)
        }
        if (query.words.isEmpty()) return if (query.part == null && query.day == null) emptyList() else fits
        val scored = fits.map { it to score(query.words, it) }.filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second >= best * 0.6 }.sortedWith(compareByDescending<Pair<SavedItem, Double>> { it.second }.thenByDescending { it.first.savedAt }).map { it.first }
    }

    fun Part.of(item: SavedItem) = when (this) {
        Part.LINK -> item.link
        Part.ADDRESS -> item.address
        Part.PHONE -> item.phone
        Part.DATE -> item.date
        Part.PRICE -> item.price
    }

    private fun score(wanted: List<String>, item: SavedItem): Double {
        val title = split(item.title)
        val rest = split(listOfNotNull(item.text, item.appName, item.translated, item.address, item.link).joinToString(" "))
        return wanted.sumOf { word ->
            when {
                title.any { same(word, it) } -> 3.0
                rest.any { same(word, it) } -> 2.0
                (title + rest).any { alike(word, it) || alike(bareWord(word), it) } -> 1.5
                SAME.any { group -> group.any { bareWord(word) == it || word == it } && (title + rest).any { have -> have in group || bareWord(have) in group } } -> 1.0
                else -> 0.0
            }
        }
    }

    private fun split(text: String) = text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length > 1 }.toSet()
    private fun bareWord(word: String) = if (word.length > 3 && word[0] in "והבלמשכ") word.drop(1) else word
    private fun bare(word: String, names: Set<String>) = word in names || bareWord(word) in names

    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val (short, long) = if (a.length < b.length) a to b else b to a
        val extra = long.length - short.length
        return short.length >= 3 && (extra <= 2 && long.endsWith(short) && long.take(extra).all { it in "והבלמשכ" } || long == short + "s" || long == short + "ים" || long == short + "ות")
    }

    /** "דני" and "Dani". Only between the two scripts, and only for words long enough not to meet by chance. */
    private fun alike(a: String, b: String) = a.length >= 3 && b.length >= 3 && a.any { it in 'א'..'ת' } != b.any { it in 'א'..'ת' } && NameMatcher.similarity(a, b) >= 0.8
}
