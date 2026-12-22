package app.ultron.assistant.core.dictation

/** One change to the dictated text, or a command to the dictation itself. */
sealed interface Edit {
    data class Say(val text: String) : Edit
    data class Mark(val mark: Char) : Edit
    data object NewLine : Edit
    data object DeleteWord : Edit
    data object DeleteSentence : Edit
    data object DeleteAll : Edit
    data object Undo : Edit
    data object Done : Edit
    data object Send : Edit
}

/**
 * Tells commands apart from text. A command word counts only next to a pause: alone, or at the end of
 * what was said. "נקודה" after a pause is a full stop, but "יש לי נקודה חשובה" is text.
 */
object DictationParser {
    private val MARKS: Map<List<String>, Edit> = buildMap {
        fun add(edit: Edit, vararg phrases: String) = phrases.forEach { put(it.split(' '), edit) }
        add(Edit.Mark('.'), "נקודה", "period", "full stop")
        add(Edit.Mark(','), "פסיק", "comma")
        add(Edit.Mark('?'), "סימן שאלה", "question mark")
        add(Edit.Mark('!'), "סימן קריאה", "exclamation mark", "exclamation point")
        add(Edit.NewLine, "שורה חדשה", "ירידת שורה", "new line", "newline", "next line")
    }

    private val COMMANDS: Map<List<String>, Edit> = buildMap {
        val delete = listOf("מחק", "מחקי", "תמחק", "תמחקי", "למחוק", "delete", "erase", "remove")
        fun add(edit: Edit, vararg phrases: String) = phrases.forEach { put(it.split(' '), edit) }
        delete.forEach { verb ->
            add(Edit.DeleteWord, "$verb מילה", "$verb את המילה", "$verb מילה אחרונה", "$verb את המילה האחרונה", "$verb word", "$verb the word", "$verb last word", "$verb the last word", "$verb a word")
            add(Edit.DeleteSentence, "$verb משפט", "$verb את המשפט", "$verb משפט אחרון", "$verb את המשפט האחרון", "$verb sentence", "$verb the sentence", "$verb last sentence", "$verb the last sentence")
            add(Edit.DeleteAll, "$verb הכל", "$verb הכול", "$verb את הכל", "$verb את הכול", "$verb all", "$verb everything", "$verb it all")
        }
        add(Edit.Undo, "בטל", "בטלי", "תבטל", "תבטלי", "ביטול", "undo", "undo that")
        add(Edit.Done, "סיימתי", "סיים", "סיימי", "סיים הכתבה", "סיימי הכתבה", "תפסיק הכתבה", "תפסיקי הכתבה", "עצור הכתבה", "עצרי הכתבה", "done", "im done", "i am done", "stop dictation", "end dictation", "finish dictation")
    }

    private val NAMES = listOf("ultron", "אולטרון", "אולטרן")
    private val SEND: Set<List<String>> =
        NAMES.flatMap { name -> listOf("send", "send it", "תשלח", "תשלחי", "שלח", "שלחי", "תשלח את זה", "תשלחי את זה").map { "$name $it".split(' ') } }.toSet()

    /** After these words the name of a mark is a noun: "עוד נקודה", "a question mark". */
    private val BEFORE_NOUN = setOf(
        "יש", "לי", "לך", "לו", "לה", "לנו", "להם", "אין", "עוד", "זאת", "זו", "זה", "זהו", "כל", "שום", "איזו", "איזה", "באיזו", "אותה", "אותו", "עם", "בלי", "את", "על", "של",
        "היא", "הוא", "הייתה", "היה", "או", "כמו", "שים", "שימי", "לשים", "תשים", "תשימי", "חסר", "חסרה", "במקום",
        "a", "an", "the", "this", "that", "another", "every", "each", "no", "one", "my", "your", "his", "her", "our", "their", "some", "any", "with", "without", "of", "or",
        "is", "called", "trial", "time", "long", "short", "first", "last", "second", "third", "final", "big", "huge", "missing", "whole", "entire",
    )

    private fun plain(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

    /** [pauses] are the numbers of words after which the user stopped for a moment. */
    fun parse(text: String, pauses: Set<Int> = emptySet()): List<Edit> {
        val words = text.split(Regex("""\s+""")).filter(String::isNotEmpty)
        val cuts = (pauses.filter { it in 1 until words.size } + words.size).toSortedSet()
        var from = 0
        return cuts.flatMap { to -> parsePart(words.subList(from, to)).also { from = to } }
    }

    private fun parsePart(words: List<String>): List<Edit> {
        if (words.isEmpty()) return emptyList()
        val clean = words.map(::plain).filter(String::isNotEmpty)
        (COMMANDS[clean] ?: MARKS[clean])?.let { return listOf(it) }
        if (clean in SEND) return listOf(Edit.Send)

        var end = words.size
        val after = ArrayDeque<Edit>()
        while (end > 0) {
            val found = (3 downTo 1).filter { it <= end }.firstNotNullOfOrNull { size ->
                val last = words.subList(end - size, end).map(::plain)
                when {
                    // The name makes it clear, so it also counts right after a sentence.
                    last in SEND -> size to Edit.Send
                    last in MARKS && !(end > size && plain(words[end - size - 1]) in BEFORE_NOUN) -> size to MARKS.getValue(last)
                    else -> null
                }
            } ?: break
            after.addFirst(found.second)
            end -= found.first
        }
        val said = words.subList(0, end).joinToString(" ")
        return (if (said.isEmpty()) emptyList() else listOf(Edit.Say(said))) + after
    }
}

/** Finds pauses from the moments at which new words arrived. */
class PauseFinder(private val pauseMillis: Long = 900) {
    private var words = 0
    private var changedAt = 0L
    private val found = mutableSetOf<Int>()

    fun heard(text: String, now: Long) {
        val count = text.split(Regex("""\s+""")).count(String::isNotEmpty)
        if (words in 1 until count && now - changedAt >= pauseMillis) found += words
        if (count != words) {
            words = count
            changedAt = now
        }
    }

    fun take(): Set<Int> = found.toSet().also { found.clear(); words = 0 }
}

/** The text of one dictation, without anything that was in the field before. */
class DictatedText {
    var text = ""
        private set
    private val earlier = ArrayDeque<String>()

    /** [before] is what stands in the field in front of the dictated text. It is read, never changed. */
    fun apply(edit: Edit, before: String) {
        val new = when (edit) {
            is Edit.Say -> text + glue(before + text, edit.text)
            is Edit.Mark -> {
                val trimmed = text.trimEnd(' ')
                // Some recognizers add their own full stop. One mark is enough.
                (if (trimmed.isNotEmpty() && trimmed.last() in ".,!?") trimmed.dropLast(1) else trimmed) + edit.mark
            }
            Edit.NewLine -> text.trimEnd(' ') + "\n"
            Edit.DeleteWord -> text.trimEnd().dropLastWhile { !it.isWhitespace() }.trimEnd(' ')
            Edit.DeleteSentence -> withoutLastSentence(text)
            Edit.DeleteAll -> ""
            Edit.Undo -> {
                if (earlier.isNotEmpty()) text = earlier.removeLast()
                return
            }
            Edit.Done, Edit.Send -> return
        }
        if (new == text) return
        earlier += text
        if (earlier.size > 100) earlier.removeFirst()
        text = new
    }

    /** How it looks while the user is still saying [partial]. */
    fun with(partial: String, before: String) = if (partial.isBlank()) text else text + glue(before + text, partial.trim())

    /** The user moved the cursor or typed. What was dictated until now belongs to them. */
    fun forget() {
        text = ""
        earlier.clear()
    }

    private fun withoutLastSentence(text: String): String {
        val body = text.trimEnd().trimEnd('.', '!', '?', ',')
        val end = body.indexOfLast { it in ".!?\n" }
        return if (end < 0) "" else body.substring(0, end + 1)
    }

    private fun glue(before: String, text: String): String {
        val starts = before.isBlank() || before.trimEnd(' ').last() in ".!?\n"
        val said = if (starts && text.first() in 'a'..'z') text.replaceFirstChar(Char::uppercase) else text
        val space = before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([{\"'״" && text.first() !in ".,!?:;)"
        return if (space) " $said" else said
    }
}
