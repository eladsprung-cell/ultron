package app.ultron.assistant.core.command

private fun units(vararg entries: Pair<String, Int>) =
    entries.flatMap { (names, seconds) -> names.split(' ').map { it to seconds } }.toMap()

private val UNITS = units(
    "second seconds sec secs שנייה שניה שניות" to 1,
    "minute minutes min mins דקה דקות דק" to 60,
    "hour hours hr hrs שעה שעות" to 3_600,
    "day days יום ימים" to 86_400,
    "week weeks שבוע שבועות" to 604_800,
)
private val DOUBLES = units("דקותיים דקתיים" to 120, "שעתיים" to 7_200, "יומיים" to 172_800, "שבועיים" to 1_209_600)

/** Reads "5 minutes", "שעה וחצי", "an hour and 20 minutes". Returns seconds, or null. */
fun parseDuration(words: List<String>): Long? {
    var total = 0.0
    var number = mutableListOf<String>()
    var lastUnit = 0
    fun amount(): Double? {
        val cleaned = number.dropWhile { it == "and" }.map { if (it.startsWith("ו") && it.length > 2) it.drop(1) else it }
        return when {
            cleaned.isEmpty() -> 1.0
            cleaned == listOf("half", "an") || cleaned == listOf("half", "a") || cleaned == listOf("חצי") -> 0.5
            cleaned == listOf("quarter", "of", "an") || cleaned == listOf("a", "quarter", "of", "an") -> 0.25
            cleaned == listOf("שלושת", "רבעי") -> 0.75
            cleaned == listOf("three", "quarters", "of", "an") || cleaned == listOf("three", "quarters", "of", "a") -> 0.75
            else -> parseNumber(cleaned)
        }
    }
    for ((i, raw) in words.withIndex()) {
        val word = if (raw.startsWith("ו") && raw.length > 2) raw.drop(1) else raw
        val double = DOUBLES[word]
        val unit = UNITS[word]
        val rest = words.drop(i)
        when {
            double != null -> { if (number.isNotEmpty()) return null; total += double; lastUnit = double / 2 }
            unit != null -> {
                // A unit with no number means one, but only at the start or after "and".
                if (number.isEmpty() && lastUnit != 0 && raw == word) return null
                total += (amount() ?: return null) * unit
                number = mutableListOf()
                lastUnit = unit
            }
            lastUnit != 0 && number.isEmpty() && (rest == listOf("וחצי") || rest == listOf("and", "a", "half")) ->
                return (total + lastUnit / 2.0).toLong()
            lastUnit != 0 && number.isEmpty() && rest == listOf("ורבע") -> return (total + lastUnit / 4.0).toLong()
            // "שעה ועשרים", "an hour and twenty": what is left are minutes.
            lastUnit == 3_600 && number.isEmpty() && (rest[0].startsWith("ו") || rest[0] == "and") && parseNumber(rest.map { it.removePrefix("ו") }.filter { it != "and" })?.let { it in 1.0..59.0 } == true ->
                return (total + parseNumber(rest.map { it.removePrefix("ו") }.filter { it != "and" })!! * 60).toLong()
            else -> number += raw
        }
    }
    return total.toLong().takeIf { number.isEmpty() && it > 0 }
}
