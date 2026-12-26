package app.ultron.assistant.core.dictation

import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** A text that the user keeps to write it by voice, such as an address. */
data class Snippet(val name: String, val text: String)

@Singleton
class Snippets @Inject constructor(private val settings: SettingsStore) {
    val all = settings.settings.map { read(it.snippets) }
    suspend fun allNow() = read(settings.current().snippets)
    suspend fun find(said: String): Snippet? = allNow().let { all -> val key = key(said); all.find { key(it.name) == key && key.isNotEmpty() } }

    /** False when it looks like a password, a code, a card or an identity number. */
    suspend fun save(name: String, text: String, before: String? = null): Boolean {
        if (isSecret(name, text) || key(name).isEmpty() || text.isBlank()) return false
        settings.update { set -> set.copy(snippets = write(read(set.snippets).filterNot { key(it.name) == key(name) || before != null && it.name == before } + Snippet(name, text))) }
        return true
    }
    suspend fun remove(name: String) = settings.update { it.copy(snippets = write(read(it.snippets).filterNot { one -> one.name == name })) }

    companion object {
        const val MOST = 60
        private const val LONGEST = 1_000
        private val SMALL = setOf("my", "the", "a", "snippet", "את", "שלי", "של", "הקטע", "קטע")
        private val SECRET_NAME = Regex("""\b(?:passwords?|passcode|pin|cvv|cvc|otp|code|credit card|card number|id|identity|passport|social security)\b|סיסמ|(?<![א-ת])ה?קוד(?![א-ת])|(?<![א-ת])ה?פין(?![א-ת])|כרטיס|אשראי|תעודת|ת\.?ז|דרכון""", RegexOption.IGNORE_CASE)
        private val PLACE = Regex("""\b(?:zip|postal|post)\b|מיקוד""", RegexOption.IGNORE_CASE)

        internal fun key(name: String) = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in SMALL }.joinToString(" ") { if (it.length > 3) it.removePrefix("ה") else it }

        fun isSecret(name: String, text: String): Boolean {
            if (PLACE.containsMatchIn(name) && text.count(Char::isDigit) in 5..7) return false
            if (SECRET_NAME.containsMatchIn(name) || Secrets.hide(text) != text || Secrets.hide("$name: $text") != "$name: $text" || MemoryRepository.looksSecret(text)) return true
            // A text that is nothing but a short number is a code. A phone number is longer and begins with 0, + or *.
            val bare = text.filterNot { it.isWhitespace() || it == '-' }
            if (bare.isNotEmpty() && bare.all(Char::isDigit) && bare.length in 3..8) return true
            // As long as a card number. One wrong digit does not make it safe to keep.
            if (Regex("""(?<![\d-])\d(?:[ -]?\d){12,18}(?![\d-])""").containsMatchIn(text)) return true
            return Regex("""(?<!\d)\d{9}(?!\d)""").findAll(text).any { isIdentity(it.value) && !Regex("0[23489]\\d+").matches(it.value) }
        }

        /** Israeli identity numbers have a check digit. */
        private fun isIdentity(number: String) = number.mapIndexed { i, c -> ((c - '0') * (i % 2 + 1)).let { if (it > 9) it - 9 else it } }.sum() % 10 == 0

        private fun clean(text: String) = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", " ").replace("\r", "")
        private fun back(text: String) = Regex("""\\(.)""").replace(text) { if (it.groupValues[1] == "n") "\n" else it.groupValues[1] }
        fun read(lines: String): List<Snippet> = lines.lines().mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { Snippet(it[0], back(it[1])) } }
        fun write(all: List<Snippet>) = all.takeLast(MOST).joinToString("\n") { "${it.name.replace(Regex("\\s+"), " ").trim().take(40)}\t${clean(it.text.trim().take(LONGEST))}" }
    }
}
