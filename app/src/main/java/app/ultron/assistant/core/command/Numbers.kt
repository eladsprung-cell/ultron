package app.ultron.assistant.core.command

private fun numbers(vararg entries: Pair<String, Int>) =
    entries.flatMap { (names, value) -> names.split(' ').map { it to value } }.toMap()

private val SMALL = numbers(
    "אפס zero" to 0, "אחת אחד one a an" to 1, "שתיים שתים שניים שתי שני two" to 2, "שלוש שלושה שלושת three" to 3,
    "ארבע ארבעה ארבעת four" to 4, "חמש חמישה חמשת five" to 5, "שש שישה ששת six" to 6, "שבע שבעה שבעת seven" to 7,
    "שמונה שמונת eight" to 8, "תשע תשעה תשעת nine" to 9, "עשר עשרה עשרת ten" to 10, "eleven" to 11, "twelve" to 12,
    "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18,
    "nineteen" to 19, "עשרים twenty" to 20, "שלושים thirty" to 30, "ארבעים forty" to 40, "חמישים fifty" to 50,
    "שישים sixty" to 60, "שבעים seventy" to 70, "שמונים eighty" to 80, "תשעים ninety" to 90, "מאתיים" to 200,
    "אלפיים" to 2_000,
)
private val HUNDRED = setOf("hundred", "מאה", "מאות")
private val THOUSAND = setOf("thousand", "אלף", "אלפים")
private val MILLION = setOf("million", "מיליון", "מליון", "מיליונים")
private val HALF = setOf("half", "חצי")
private val QUARTER = setOf("quarter", "רבע")

/** "ועשר" is "and ten". Words such as "ורוד" are not numbers either way, so nothing is lost. */
private fun plain(word: String) = if (word.length > 2 && word[0] == 'ו') word.drop(1) else word

/** Reads a whole number phrase, in digits or words. Null when it is anything else. */
fun parseNumber(words: List<String>): Double? {
    if (words.isEmpty()) return null
    if (words.size == 1) words[0].replace(",", "").toDoubleOrNull()?.let { return it }
    var total = 0.0
    var group = 0.0
    var previous = Int.MAX_VALUE
    var seen = false
    var fraction = false
    words.forEachIndexed { i, raw ->
        val word = plain(raw)
        val small = SMALL[word]
        val digits = word.toIntOrNull()
        when {
            fraction -> return null
            raw == "and" -> if (!seen || i == words.lastIndex) return null
            // "two and a half": the "a" belongs to the half.
            word == "a" && words.getOrNull(i + 1) in HALF + QUARTER -> Unit
            // "שמונה עשרה" is eighteen: a digit followed by ten.
            (word == "עשרה" || word == "עשר") && raw == word && previous in 1..9 -> { group += 10; previous = 10 }
            small != null -> {
                if (small >= previous || (previous in 1..9)) return null
                group += small
                previous = if (small == 0) 0 else small
            }
            digits != null -> if (seen) return null else { group = digits.toDouble(); previous = 1 }
            word in HUNDRED -> {
                if (previous < 10 && group > 0) group += (previous * 99).toDouble() else if (group == 0.0) group = 100.0 else return null
                previous = 100
            }
            word in THOUSAND -> {
                total += (if (group == 0.0) 1.0 else group) * 1_000
                group = 0.0
                previous = 1_000
            }
            word in MILLION -> {
                total = (if (total + group == 0.0) 1.0 else total + group) * 1_000_000
                group = 0.0
                previous = 1_000_000
            }
            word in HALF -> { group += 0.5; fraction = true }
            word in QUARTER -> { group += 0.25; fraction = true }
            else -> return null
        }
        seen = true
    }
    return (total + group).takeIf { seen }
}
