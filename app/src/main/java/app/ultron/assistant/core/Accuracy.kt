package app.ultron.assistant.core

import android.content.Context
import android.content.SharedPreferences
import app.ultron.assistant.core.offline.wrongWords
import app.ultron.assistant.core.speech.Language

/**
 * How often Ultron hears and does the right thing on this phone. Only counts are kept, never what was said.
 * They stay on the phone unless the user copies the report.
 */
object Accuracy {
    /** How something that was said aloud ended. */
    enum class End(val label: String) {
        DONE("done by the phone"), ANSWERED("answered by the AI"), REFUSED("the user said no"), FAILED("not done"), NO_ANSWER("the AI gave no answer"),
    }

    /** One reading test. Null when that recognizer heard nothing at all. */
    data class Reading(val sentences: Int, val words: Int, val commands: Int, val phoneWrong: Int?, val phoneRight: Int?, val ownWrong: Int?, val ownRight: Int?)

    private var file: SharedPreferences? = null
    private var last: Pair<String, Long>? = null
    private const val AGAIN_MILLIS = 30_000L

    fun start(context: Context) { file = context.getSharedPreferences("accuracy", Context.MODE_PRIVATE); last = null }

    fun count(end: End) = add(end.name)
    private fun add(name: String) { file?.let { it.edit().putInt(name, it.getInt(name, 0) + 1).apply() } }
    private fun number(name: String) = file?.getInt(name, 0) ?: 0

    /** Saying nearly the same again within half a minute means that the first time was not right. The words are only compared, in memory. */
    fun heard(text: String, now: Long) {
        val before = last
        last = text to now
        if (before == null || now - before.second > AGAIN_MILLIS) return
        val words = text.trim().split(Regex("\\s+")).size
        if (words >= 2 && wrongWords(before.first, text) * 2 <= words) add("AGAIN")
    }

    val total get() = End.entries.sumOf { number(it.name) }

    /** Percent of what was said aloud that was done or answered, and not said again. An estimate: nobody checks if an answer was true. */
    fun everyday(): Int? {
        // A "no" to a question is the user's choice and says nothing about hearing.
        val all = total - number(End.REFUSED.name)
        return if (all <= 0) null else ((number(End.DONE.name) + number(End.ANSWERED.name) - number("AGAIN")).coerceAtLeast(0) * 100 / all)
    }

    fun read(language: Language, online: Boolean, result: Reading) {
        val key = "${language.tag}.${if (online) "online" else "offline"}"
        with(result) { file?.edit()?.putString(key, listOf(sentences, words, commands, phoneWrong, phoneRight, ownWrong, ownRight).joinToString(",") { it?.toString().orEmpty() })?.apply() }
    }

    fun reading(language: Language, online: Boolean): Reading? {
        val all = file?.getString("${language.tag}.${if (online) "online" else "offline"}", null)?.split(',')?.map(String::toIntOrNull) ?: return null
        return if (all.size != 7) null else Reading(all[0] ?: return null, all[1] ?: return null, all[2] ?: return null, all[3], all[4], all[5], all[6])
    }

    fun clear() { file?.edit()?.clear()?.apply(); last = null }

    fun report(): List<String> = buildList {
        add("Said aloud: $total" + if (total == 0) "" else ". " + End.entries.joinToString { "${it.label} ${number(it.name)}" } + ", said again ${number("AGAIN")}. Went well, estimate: ${everyday() ?: 0}%")
        for (language in Language.entries) for (online in listOf(true, false)) reading(language, online)?.let { one ->
            fun words(wrong: Int?) = if (wrong == null || one.words == 0) "heard nothing" else "${(100 - wrong * 100 / one.words).coerceAtLeast(0)}% of the words"
            fun commands(right: Int?) = if (right == null || one.commands == 0) "" else ", $right of ${one.commands} commands"
            add("Reading test, ${language.tag}, ${if (online) "with" else "without"} internet, ${one.sentences} sentences: phone ${words(one.phoneWrong)}${commands(one.phoneRight)}; Ultron's own ${words(one.ownWrong)}${commands(one.ownRight)}")
        }
    }
}
