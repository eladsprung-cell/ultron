package app.ultron.assistant.core.chat

import app.ultron.assistant.core.data.Message

/** One question of the user and what Ultron answered. [local] ones never left the phone, and stay there. */
data class Topic(val asked: String, val answered: String, val local: Boolean)

/** The topics of the open chat. */
object Topics {
    private val SMALL = setOf(
        "the", "a", "an", "is", "are", "was", "what", "whats", "how", "do", "does", "did", "you", "to", "of", "in", "on", "for", "and", "it", "me", "my", "about", "tell", "please", "can", "who", "when", "where", "why", "that", "this", "with",
        "מה", "איך", "של", "את", "על", "עם", "זה", "יש", "לי", "אני", "אתה", "הוא", "היא", "מי", "מתי", "איפה", "למה", "כמה", "אם", "גם", "לא", "כן", "תגיד", "תגידי", "ספר", "ספרי", "לך",
    )
    private fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 && it !in SMALL }.toSet()
    // "מזג" and "המזג" and "במזג" are one word.
    private fun same(one: String, two: String) = one == two || one.trimStart('ה', 'ב', 'ל', 'מ', 'ו', 'ש', 'כ').let { it.length > 2 && it == two.trimStart('ה', 'ב', 'ל', 'מ', 'ו', 'ש', 'כ') } || one.length > 3 && one.removeSuffix("s") == two.removeSuffix("s")
    private fun Set<String>.shares(other: Set<String>) = any { one -> other.any { same(one, it) } }

    fun of(messages: List<Message>): List<Topic> = messages.zipWithNext().filter { (one, two) -> one.fromUser && !two.fromUser && one.error == null && two.error == null && one.text.isNotBlank() && two.text.isNotBlank() }
        .map { (one, two) -> Topic(one.text, two.text, one.localOnly || two.localOnly) }

    /** With no [wanted], the newest topic that is not the one of the last answer. */
    fun back(all: List<Topic>, wanted: String?): Topic? {
        val look = wanted?.let(::words)
        if (look != null && look.isNotEmpty()) return all.lastOrNull { look.shares(words(it.asked)) } ?: all.lastOrNull { look.shares(words(it.answered)) }
        val now = all.lastOrNull() ?: return null
        val about = words(now.asked)
        return all.dropLast(1).lastOrNull { val its = words(it.asked); its.isNotEmpty() && !its.shares(about) }
    }
}
