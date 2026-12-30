package app.ultron.assistant.core.names

import kotlin.math.max
import kotlin.math.min

/**
 * Compares names across Hebrew and English by their sound: "דני" and "Dani", "וואטסאפ" and
 * "WhatsApp". Both are turned into the same small alphabet. Hebrew often leaves vowels out, so a
 * missing vowel costs little.
 */
object NameMatcher {
    private val ENGLISH_PAIRS = listOf(
        "tch" to "C", "sch" to "S", "sh" to "S", "ch" to "C", "ph" to "f", "th" to "t", "ts" to "X", "tz" to "X",
        "ck" to "k", "qu" to "kw", "ee" to "i", "oo" to "u", "ou" to "u", "ea" to "i", "x" to "ks",
    )
    private val ENGLISH = mapOf(
        'c' to 'k', 'q' to 'k', 'z' to 'z', 'y' to 'i', 'o' to 'u', 'w' to 'v', 'u' to 'u', 'h' to 'h', 'e' to 'e', 'j' to 'j', 'C' to 'C',
    )
    private val HEBREW = mapOf(
        'א' to 'a', 'ב' to 'b', 'ג' to 'g', 'ד' to 'd', 'ה' to 'h', 'ו' to 'u', 'ז' to 'z', 'ח' to 'C', 'ט' to 't', 'י' to 'i',
        'כ' to 'k', 'ך' to 'C', 'ל' to 'l', 'מ' to 'm', 'ם' to 'm', 'נ' to 'n', 'ן' to 'n', 'ס' to 's', 'ע' to 'a', 'פ' to 'p',
        'ף' to 'f', 'צ' to 'X', 'ץ' to 'X', 'ק' to 'k', 'ר' to 'r', 'ש' to 'S', 'ת' to 't',
    )
    private const val VOWELS = "aeiuh"

    /** Letters that sound close enough to be the same name in the two languages. */
    private val CLOSE = setOf("bv", "pf", "Ss", "uv", "kC", "ae", "ie", "hC", "jg", "Xs", "ah", "eh", "zs", "Ck", "XC", "ui", "ji").flatMap { listOf(it, it.reversed()) }.toSet()

    fun sound(name: String): String {
        var text = name.lowercase().replace(Regex("""[\p{M}'’"״׳]"""), "").replace("וו", "v").replace("ג׳", "j")
        ENGLISH_PAIRS.forEach { (from, to) -> text = text.replace(from, to) }
        val letters = text.mapNotNull { letter ->
            when {
                letter in 'א'..'ת' -> HEBREW[letter]
                letter == 'v' || letter == 'S' || letter == 'X' || letter == 'C' -> letter
                letter in 'a'..'z' -> ENGLISH[letter] ?: letter
                letter.isDigit() -> letter
                else -> null
            }
        }
        return letters.fold(StringBuilder()) { done, letter -> if (done.lastOrNull() == letter) done else done.append(letter) }.toString()
    }

    /** From 0 (nothing alike) to 1 (the same). */
    fun similarity(a: String, b: String): Double {
        val plainA = plain(a)
        val plainB = plain(b)
        if (plainA.isEmpty() || plainB.isEmpty()) return 0.0
        if (plainA == plainB) return 1.0
        val first = sound(a)
        val second = sound(b)
        if (first.isEmpty() || second.isEmpty()) return 0.0
        // Names in the same script are compared more strictly, so "Dana" is not "Dani".
        val limit = if (isHebrew(a) == isHebrew(b)) 0.95 else 0.99
        return min(limit, 1 - distance(first, second, sameScript = isHebrew(a) == isHebrew(b)) / max(first.length, second.length))
    }

    private fun plain(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
    private fun isHebrew(text: String) = text.any { it in 'א'..'ת' }

    private fun distance(a: String, b: String, sameScript: Boolean): Double {
        val vowel = if (sameScript) 0.8 else 0.25
        fun missing(letter: Char) = if (letter in VOWELS) vowel else 1.0
        var previous = DoubleArray(b.length + 1)
        for (j in b.indices) previous[j + 1] = previous[j] + missing(b[j])
        for (i in a.indices) {
            val row = DoubleArray(b.length + 1)
            row[0] = previous[0] + missing(a[i])
            for (j in b.indices) {
                val swap = when {
                    a[i] == b[j] -> 0.0
                    "${a[i]}${b[j]}" in CLOSE -> if (sameScript) 0.6 else 0.2
                    a[i] in VOWELS && b[j] in VOWELS -> if (sameScript) 0.8 else 0.6
                    else -> 1.0
                }
                row[j + 1] = minOf(previous[j] + swap, previous[j + 1] + missing(a[i]), row[j] + missing(b[j]))
            }
            previous = row
        }
        return previous[b.length]
    }

    data class Scored<T>(val item: T, val score: Double)

    /**
     * The items whose name fits [wanted], best first, and only those that are about equally good.
     * One result means a clear match. Several mean that the user should be asked.
     */
    fun <T> find(wanted: String, items: List<T>, names: (T) -> List<String>): List<T> = find(wanted, items, MINIMUM, names)

    /** With another [minimum]: lower only where the user is asked anyway. */
    fun <T> find(wanted: String, items: List<T>, minimum: Double, names: (T) -> List<String>): List<T> {
        val scored = items.map { item -> Scored(item, names(item).maxOfOrNull { score(wanted, it) } ?: 0.0) }
        val best = scored.maxOfOrNull { it.score } ?: return emptyList()
        if (best < minimum) return emptyList()
        val margin = if (best == 1.0) 0.001 else 0.05
        return scored.filter { it.score >= best - margin }.sortedByDescending { it.score }.map { it.item }
    }

    /** "Dani" also fits "Dani Cohen", a little less than a full match. */
    private fun score(wanted: String, name: String): Double {
        val full = similarity(wanted, name)
        val words = name.split(' ', '-').filter { it.isNotBlank() }
        val size = wanted.trim().split(' ').size
        if (words.size <= size) return full
        val part = (0..words.size - size).maxOf { similarity(wanted, words.subList(it, it + size).joinToString(" ")) * if (it == 0) 0.98 else 0.96 }
        return max(full, part)
    }

    private const val MINIMUM = 0.74
}
