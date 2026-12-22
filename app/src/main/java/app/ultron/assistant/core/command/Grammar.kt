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
class Phrase(val action: String, val language: Language, val pattern: String, val constants: Map<String, Any>, val sentences: List<String>)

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
                    phrases += Phrase(action, language, pattern, constants, expand(replaceShortcuts(pattern)))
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
            while (position < pattern.length) {
                val letter = pattern[position++]
                val pieces = when (letter) {
                    end -> { options += current; return options }
                    '(' -> choices(')')
                    '[' -> choices(']') + ""
                    '|' -> { options += current; current = listOf(""); continue }
                    '{' -> { val close = pattern.indexOf('}', position); listOf("{" + pattern.substring(position, close + 1)).also { position = close + 1 } }
                    else -> listOf(letter.toString())
                }
                current = current.flatMap { start -> pieces.map { start + it } }
                require(current.size <= 20_000) { "Too many variations: $pattern" }
            }
            require(end == null) { "Missing $end in $pattern" }
            return options + current
        }
        return choices(null).map { it.trim().replace(Regex("\\s+"), " ") }.distinct()
    }
}

/** All phrases in one tree, so a sentence is compared with every phrase at once. */
class Grammar(phrases: List<Phrase>) {
    private class Slot(val prefix: String, val name: String, val type: SlotType, val next: Node = Node())
    private class Node {
        val words = HashMap<String, Node>()
        val slots = mutableListOf<Slot>()
        var phrase: Phrase? = null
    }

    data class Match(val call: ActionCall, val exactWords: Int, val splittable: Boolean, val textWords: Int)

    private val root = Node()

    init {
        phrases.forEach { phrase -> phrase.sentences.forEach { add(it, phrase) } }
    }

    private fun add(sentence: String, phrase: Phrase) {
        var node = root
        SLOT.split(sentence).let { texts ->
            val slots = SLOT.findAll(sentence).toList()
            texts.forEachIndexed { i, text ->
                val slot = slots.getOrNull(i)
                // "ל{time:time}": the letter belongs to the first word of the slot.
                val prefix = if (slot != null) text.takeLastWhile { it != ' ' } else ""
                words(text.removeSuffix(prefix)).forEach { word -> node = node.words.getOrPut(word) { Node() } }
                if (slot != null) {
                    val (name, type) = slot.destructured
                    val found = node.slots.find { it.prefix == prefix && it.name == name && it.type.name.equals(type, true) }
                        ?: Slot(prefix, name, SlotType.valueOf(type.uppercase())).also { node.slots += it }
                    node = found.next
                }
            }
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
        val SLOT = Regex("""\{(\w+):(\w+)}""")
        const val MAX_WORDS = 40
    }
}
