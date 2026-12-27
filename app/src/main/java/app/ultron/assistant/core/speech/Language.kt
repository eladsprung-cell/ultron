package app.ultron.assistant.core.speech

import java.util.Locale

enum class Language(val tag: String) {
    HEBREW("he-IL"), ENGLISH("en-US");

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        /** Android and speech engines use both the new and the old code for Hebrew. */
        fun of(code: String?): Language? = when (code?.substringBefore('-')?.substringBefore('_')?.lowercase()) {
            "he", "iw", "heb" -> HEBREW
            "en", "eng" -> ENGLISH
            else -> null
        }

        private fun of(letter: Char): Language? = when {
            letter in '\u0590'..'\u05FF' -> HEBREW
            letter in 'a'..'z' || letter in 'A'..'Z' -> ENGLISH
            else -> null
        }

        /** The language most letters are written in, or null when there are none. */
        fun dominant(text: String): Language? {
            val counts = text.mapNotNull(::of).groupingBy { it }.eachCount()
            return counts.maxByOrNull { it.value }?.key
        }

        /** Splits mixed text so that each part can be read by the right voice. */
        fun split(text: String): List<Pair<Language?, String>> {
            val parts = mutableListOf<Pair<Language?, StringBuilder>>()
            Regex("""\S+\s*""").findAll(text.filterNot { it in '\u2066'..'\u2069' }).forEach { match ->
                val language = dominant(match.value)
                val last = parts.lastOrNull()
                when {
                    last == null -> parts += language to StringBuilder(match.value)
                    language == null || language == last.first -> last.second.append(match.value)
                    last.first == null -> parts[parts.lastIndex] = language to last.second.append(match.value)
                    else -> parts += language to StringBuilder(match.value)
                }
            }
            return parts.map { (language, part) -> language to part.toString().trim() }
        }
    }
}
