package app.ultron.assistant.core.speech

/** Collects streamed text and hands out whole sentences, so speaking can start early. */
class SentenceSplitter {
    private val buffer = StringBuilder()

    fun add(text: String): List<String> {
        buffer.append(text)
        val sentences = mutableListOf<String>()
        var start = 0
        END.findAll(buffer).forEach { match ->
            val sentence = speakable(buffer.substring(start, match.range.last + 1))
            // "1." at the start of a list is not a sentence. Wait for its text.
            if (sentence.any(Char::isLetter)) {
                sentences += sentence
                start = match.range.last + 1
            }
        }
        buffer.delete(0, start)
        return sentences
    }

    fun finish(): String? = speakable(buffer.toString()).also { buffer.clear() }.takeIf { it.any(Char::isLetterOrDigit) }

    private companion object {
        /** A full stop counts only when a space follows it, so "3.5" stays whole. */
        val END = Regex("""[.!?…]+["')\]]*\s+|\n+""")
        fun speakable(text: String) = plainText(text).trim()
    }
}

/** Removes formatting marks that a model may add even though it was asked for plain text. */
fun plainText(text: String): String = text
    .replace(Regex("""(?m)^\s{0,3}(#{1,6}|[*-])\s+"""), "")
    .replace("**", "")
    .replace("`", "")
