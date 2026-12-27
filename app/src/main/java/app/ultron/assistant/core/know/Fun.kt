package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText
import javax.inject.Inject
import javax.inject.Singleton

/** Jokes, facts, riddles and kind words from fun.txt. Each comes once before any comes again. */
@Singleton
class Fun @Inject constructor() {
    class Riddle(val question: LocalizedText, val answer: LocalizedText)

    private val lines by lazy {
        checkNotNull(javaClass.classLoader?.getResource("fun.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line -> line.split('|').map(String::trim) }.groupBy({ it[0] }, { it.drop(1) })
    }
    private val waiting = mutableMapOf<String, ArrayDeque<List<String>>>()
    @Synchronized private fun next(kind: String): List<String> {
        val left = waiting.getOrPut(kind) { ArrayDeque() }
        if (left.isEmpty()) left += lines.getValue(kind).shuffled()
        return left.removeFirst()
    }

    /** Word plays cannot be translated, so each language has its own. */
    fun joke(): LocalizedText = LocalizedText(next("joke he")[0], next("joke en")[0])
    private fun pair(kind: String) = next(kind).let { (english, hebrew) -> LocalizedText(hebrew, english) }
    fun fact() = pair("fact")
    fun kindWord() = pair("kind")
    fun push() = pair("push")
    /** Sayings and tongue twisters belong to their language. */
    fun pick(kind: String): LocalizedText? = when (kind) {
        "proverb", "twister" -> LocalizedText(next("$kind he")[0], next("$kind en")[0])
        "rather", "ask", "meal", "todo", "pet", "magic", "dare", "fortune", "workout", "tease", "word" -> pair(kind)
        else -> null
    }

    /** The last riddle, until its answer was asked for. */
    @Volatile var open: Riddle? = null
        private set
    fun riddle(): Riddle = next("riddle").let { (english, answer, hebrew, hebrewAnswer) -> Riddle(LocalizedText(hebrew, english), LocalizedText(hebrewAnswer, answer)) }.also { open = it }
    fun solve(): Riddle? = open.also { open = null }

    internal fun all(kind: String) = lines.getValue(kind)
}
