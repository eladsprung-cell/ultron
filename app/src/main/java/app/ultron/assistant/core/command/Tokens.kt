package app.ultron.assistant.core.command

/** One word of a sentence: how it is compared, and where it stands in the original text. */
data class Token(val word: String, val start: Int, val end: Int)

private val WORD = Regex("""[ap]\.m\b\.?|[\p{L}\p{M}'’‘"״׳]+|\d+(?:[.:,/]\d+)*|%""", RegexOption.IGNORE_CASE)
private val DROPPED = Regex("""[\p{M}'’‘"״׳]""")
/** "Thursday's alarm" is about Thursday. "Thursdays" stays, because it is every Thursday. */
private val OF_DAY = Regex("""^((?:sun|mon|tues|wednes|thurs|fri|satur)day)['’]s$""")
internal const val PREFIXES = "בלהומשכ"

internal fun String.isHebrew() = isNotEmpty() && this[0] in 'א'..'ת'

/**
 * Splits text into comparable words. Case, vowel points and quotes are ignored, and hyphens split
 * words. A Hebrew one-letter prefix is joined to what follows, so "ב-7", "ב 7" and "ב7" are the same.
 */
fun tokenize(text: String): List<Token> {
    val tokens = mutableListOf<Token>()
    for (match in WORD.findAll(text)) {
        val word = when (match.value.lowercase().take(3)) {
            "a.m" -> "am"
            "p.m" -> "pm"
            else -> match.value.lowercase().replace(OF_DAY, "$1").replace(DROPPED, "")
        }
        if (word.isEmpty()) continue
        val last = tokens.lastOrNull()
        if (last != null && last.word.length == 1 && last.word[0] in PREFIXES) {
            tokens[tokens.lastIndex] = Token(last.word + word, last.start, match.range.last + 1)
        } else {
            tokens += Token(word, match.range.first, match.range.last + 1)
        }
    }
    return tokens
}

internal fun words(text: String) = tokenize(text).map { it.word }
