package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime

/** What a {slot} in a phrase may contain. */
enum class SlotType {
    /** Any words. Joined words such as "milk and eggs" stay together. */
    TEXT,
    /** The name of an app, a contact or a list. */
    NAME,
    NUMBER, DURATION, TIME, DAYS,
    /** A day with or without an hour. */
    WHEN;

    fun read(words: List<String>, original: String, now: LocalDateTime): Any? = when (this) {
        TEXT, NAME -> original.trim().ifEmpty { null }
        NUMBER -> parseNumber(words)
        DURATION -> parseDuration(words)?.toDouble()
        TIME -> parseTime(words, now)?.withNano(0)?.toString()
        WHEN -> readTime(words, now)?.let { if (it.onlyDay) it.time.toLocalDate().toString() else it.time.withNano(0).toString() }
        DAYS -> parseDays(words)?.joinToString(",") { it.name }
    }
}

/** A phrase as written in the data files, with all of its variations. */
class Phrase(val action: String, val language: Language, val pattern: String, val constants: Map<String, Any>, private val expand: () -> List<String>) {
    /** Made again each time. All of them together would fill megabytes of memory for nothing. */
    val sentences: List<String> get() = expand()
}

/** Splitting thousands of sentences into words takes long on a phone, and they use the same few words. */
internal class WordCache {
    private val known = HashMap<String, List<String>>()
    fun of(text: String): List<String> {
        val found = ArrayList<String>()
        for (piece in text.split(' ')) if (piece.isNotEmpty()) found += known.getOrPut(piece) { words(piece) }
        // A Hebrew letter that stands alone is joined to the next word.
        return if (found.any { it.length == 1 && it[0] in 'א'..'ת' }) words(text) else found
    }
}

/**
 * Reads the phrase files. Format:
 *
 * ```
 * let on = (turn|switch) on      a shortcut, used as <on>
 * [flashlight_on]                the action that the next lines start
 * en <on> [the] flashlight       a phrase. (a|b) is a choice and [a] may be left out
 * en set volume to {percent:number}
 * -> page=wifi                   values given to the action by the phrases below. * is the whole sentence
 * en open {_app:text} and ...    a part that starts with _ is not given to the action
 * ```
 */
class PhraseParser {
    private val shortcuts = mutableMapOf<String, String>()

    fun parse(text: String): List<Phrase> {
        val phrases = mutableListOf<Phrase>()
        var action = ""
        var constants = emptyMap<String, Any>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            when {
                line.startsWith("let ") -> {
                    val (name, value) = line.removePrefix("let ").split("=", limit = 2)
                    shortcuts[name.trim()] = value.trim()
                }
                line.startsWith("[") && line.endsWith("]") && ' ' !in line -> {
                    action = line.trim('[', ']')
                    constants = emptyMap()
                }
                line.startsWith("->") -> constants = line.removePrefix("->").split(',').filter { it.isNotBlank() }
                    .associate { it.substringBefore('=').trim() to constant(it.substringAfter('=').trim()) }
                else -> {
                    val language = Language.of(line.take(2)) ?: error("Bad line: $line")
                    val pattern = line.drop(3)
                    val whole = replaceShortcuts(pattern)
                    phrases += Phrase(action, language, pattern, constants) { expand(whole) }
                }
            }
        }
        return phrases
    }

    private fun constant(value: String): Any = value.toDoubleOrNull() ?: value.toBooleanStrictOrNull() ?: value

    private fun replaceShortcuts(pattern: String): String {
        val result = Regex("<(\\w+)>").replace(pattern) { shortcuts[it.groupValues[1]] ?: error("Unknown <${it.groupValues[1]}> in $pattern") }
        return if ('<' in result) replaceShortcuts(result) else result
    }

    private fun expand(pattern: String): List<String> {
        var position = 0
        fun choices(end: Char?): List<String> {
            val options = mutableListOf<String>()
            var current = listOf("")
            // Letters are added together, and not one by one to every variation.
            var from = position
            fun letters(until: Int) { if (until > from) { val run = pattern.substring(from, until); current = current.map { it + run } } }
            while (position < pattern.length) {
                val letter = pattern[position++]
                val pieces = when (letter) {
                    end, '|', '(', '[' -> { letters(position - 1); if (letter == end) { options += current; return options } else if (letter == '|') null else if (letter == '(') choices(')') else choices(']') + "" }
                    '{' -> { position = pattern.indexOf('}', position) + 1; continue }
                    else -> continue
                }
                from = position
                if (pieces == null) { options += current; current = listOf("") } else current = current.flatMap { start -> pieces.map { start + it } }
                require(current.size <= 20_000) { "Too many variations: $pattern" }
            }
            require(end == null) { "Missing $end in $pattern" }
            letters(position)
            return options + current
        }
        return choices(null).map(::tidy).distinct()
    }

    private fun tidy(text: String) = if ("  " in text) text.split(' ').filter(String::isNotEmpty).joinToString(" ") else text.trim()
}

/** All phrases in one tree, so a sentence is compared with every phrase at once. */
class Grammar(phrases: List<Phrase>) {
    private class Slot(val prefix: String, val name: String, val type: SlotType, val next: Node = Node())
    private class Node {
        val words = HashMap<String, Node>(4)
        var slots = emptyList<Slot>()
        var phrase: Phrase? = null
    }

    data class Match(val call: ActionCall, val exactWords: Int, val splittable: Boolean, val textWords: Int)

    private val root = Node()
    private var cache: WordCache? = WordCache()

    init {
        phrases.forEach { phrase -> phrase.sentences.forEach { add(it, phrase) } }
        cache = null
    }

    private fun add(sentence: String, phrase: Phrase) {
        var node = root
        var from = 0
        while (true) {
            val open = sentence.indexOf('{', from)
            val text = sentence.substring(from, if (open < 0) sentence.length else open)
            // "ל{time:time}": the letter belongs to the first word of the slot.
            val prefix = if (open >= 0) text.takeLastWhile { it != ' ' } else ""
            cache!!.of(text.removeSuffix(prefix)).forEach { word -> node = node.words.getOrPut(word) { Node() } }
            if (open < 0) break
            val close = sentence.indexOf('}', open)
            val name = sentence.substring(open + 1, sentence.indexOf(':', open))
            val type = sentence.substring(open + name.length + 2, close)
            val found = node.slots.find { it.prefix == prefix && it.name == name && it.type.name.equals(type, true) }
                ?: Slot(prefix, name, SlotType.valueOf(type.uppercase(java.util.Locale.ROOT))).also { node.slots += it }
            node = found.next
            from = close + 1
        }
        if (node.phrase == null) node.phrase = phrase
    }

    fun match(text: String, now: LocalDateTime, skip: Set<String> = emptySet()): Match? {
        val tokens = tokenize(text)
        if (tokens.isEmpty() || tokens.size > MAX_WORDS) return null
        var best: Match? = null

        fun visit(node: Node, position: Int, values: Map<String, Any>, exact: Int, hasName: Boolean, textWords: Int, fixedEnd: Boolean = false) {
            if (position == tokens.size) {
                val phrase = node.phrase?.takeIf { it.action !in skip } ?: return
                val found = best
                if (found == null || exact > found.exactWords || exact == found.exactWords && textWords < found.textWords) {
                    best = Match(ActionCall(phrase.action, phrase.constants.mapValues { if (it.value == "*") text.trim() else it.value } + values.filterKeys { !it.startsWith('_') }), exact, hasName || textWords > 0 && fixedEnd, textWords)
                }
                return
            }
            node.words[tokens[position].word]?.let { visit(it, position + 1, values, exact + 1, hasName, textWords, fixedEnd = true) }
            for (slot in node.slots) {
                val first = tokens[position].word
                if (!first.startsWith(slot.prefix) || first.length == slot.prefix.length) continue
                for (end in position + 1..tokens.size) {
                    val words = listOf(first.drop(slot.prefix.length)) + tokens.subList(position + 1, end).map { it.word }
                    val from = tokens[position].start + slot.prefix.length
                    val original = text.substring(from, tokens[end - 1].end).trimStart('-', ' ', '־')
                    val value = slot.type.read(words, original, now) ?: continue
                    visit(
                        slot.next, end, values + (slot.name to value), exact,
                        hasName || slot.type == SlotType.NAME,
                        textWords + if (slot.type == SlotType.TEXT || slot.type == SlotType.NAME) end - position else 0,
                    )
                }
            }
        }
        visit(root, 0, emptyMap(), 0, hasName = false, textWords = 0)
        return best
    }

    private companion object {
        const val MAX_WORDS = 40
    }
}
