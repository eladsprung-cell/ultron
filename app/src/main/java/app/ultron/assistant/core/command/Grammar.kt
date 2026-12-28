package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime

/** "15th" is the words "15" and "th". It is a number only in a phrase that asks for one: "at 5th avenue" is no hour. */
private val ORDINAL = setOf("st", "nd", "rd", "th")

/** What a {slot} in a phrase may contain. */
enum class SlotType {
    /** Any words. Joined words such as "milk and eggs" stay together. */
    TEXT,
    /** The name of an app, a contact or a list. */
    NAME,
    NUMBER, DURATION, TIME, DAYS,
    /** A duration of less than a day: "every hour", but not "every day". */
    SPAN,
    /** A day with or without an hour. */
    WHEN;

    fun read(words: List<String>, original: String, now: LocalDateTime): Any? = when (this) {
        TEXT, NAME -> original.trim().ifEmpty { null }
        NUMBER -> parseNumber(if (words.size == 2 && words[1] in ORDINAL && words[0].all(Char::isDigit)) words.take(1) else words)
        DURATION -> parseDuration(words)?.toDouble()
        SPAN -> parseDuration(words)?.takeIf { it < 86_400 }?.toDouble()
        TIME -> parseTime(words, now)?.withNano(0)?.toString()
        WHEN -> readTime(words, now)?.let { if (it.onlyDay) it.time.toLocalDate().toString() else it.time.withNano(0).toString() }
        DAYS -> parseDays(words)?.joinToString(",") { it.name }
    }
}

/** A phrase as written in the data files, with all of its variations. */
class Phrase(val action: String, val language: Language, val pattern: String, val constants: Map<String, Any>, internal val whole: String, private val expand: () -> List<String>) {
    /** Every variation, written out again each time. Only for examples and tests: there are more than 50,000. */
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
                line.startsWith("->") -> constants = line.removePrefix("->").split(',').filter { it.isNotBlank() }.onEach { require(it.count { sign -> sign == '=' } == 1) { "A comma is missing: $line" } }
                    .associate { it.substringBefore('=').trim() to constant(it.substringAfter('=').trim()) }
                else -> {
                    val language = Language.of(line.take(2)) ?: error("Bad line: $line")
                    val pattern = line.drop(3)
                    val whole = replaceShortcuts(pattern)
                    phrases += Phrase(action, language, pattern, constants, whole) { expand(whole) }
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

/**
 * All phrases at once. Each phrase is a small net in which its variations share their ends, and a sentence walks
 * through all the nets together. Writing out the variations made a tree of 80,000 parts at every start of the app.
 */
class Grammar(phrases: List<Phrase>) {
    private class Edge(val word: String, val next: Node)
    private class Slot(val prefix: String, val name: String, val type: SlotType, val next: Node)
    private class Node(val order: Int, val phrase: Phrase) {
        val words = ArrayList<Edge>(2)
        val slots = ArrayList<Slot>(0)
        var end = false
    }
    /** A place in the net, with the letters of a word that is not finished yet. */
    private data class At(val node: Node, val letters: String)

    data class Match(val call: ActionCall, val exactWords: Int, val splittable: Boolean, val textWords: Int) {
        fun with(other: ActionCall) = copy(call = other)
    }

    /** Where phrases begin. Most begin with a word, so only a few of them are looked at. */
    private val firstWords = HashMap<String, MutableList<Node>>()
    private val firstSlots = ArrayList<Slot>()
    /** The words of each action, for [ActionPicker]. */
    internal val wordsOf = HashMap<String, MutableSet<String>>()

    init {
        val cache = WordCache()
        phrases.forEachIndexed { order, phrase ->
            val start = Net(order, phrase, cache).start
            start.words.forEach { edge -> firstWords.getOrPut(edge.word) { ArrayList(2) }.let { if (edge.next !in it) it += edge.next } }
            firstSlots += start.slots
        }
    }

    /** Reads one pattern. Different ways to the same place in the pattern meet there again. */
    private inner class Net(private val order: Int, private val phrase: Phrase, private val cache: WordCache) {
        private val pattern = phrase.whole
        private val known = wordsOf.getOrPut(phrase.action) { HashSet() }
        private var position = 0
        val start = Node(order, phrase)

        init {
            val ends = choices(setOf(At(start, "")), null)
            val last = Node(order, phrase).also { it.end = true }
            ends.forEach { (node, letters) -> if (letters.isBlank()) node.end = true else connect(node, letters, last) }
        }

        private fun connect(from: Node, letters: String, to: Node) {
            val words = cache.of(letters)
            if (words.size == 1) { known += words[0]; from.words += Edge(words[0], to); return }
            var node = from
            words.forEachIndexed { i, word ->
                known += word
                val next = if (i == words.lastIndex) to else Node(order, phrase)
                node.words += Edge(word, next)
                node = next
            }
        }

        private fun choices(from: Set<At>, end: Char?): Set<At> {
            val done = LinkedHashSet<At>()
            var current = from
            while (position < pattern.length) {
                val letter = pattern[position++]
                when (letter) {
                    end -> { done += current; return done }
                    '|' -> { done += current; current = from }
                    '(' -> current = choices(current, ')')
                    '[' -> current = choices(current, ']') + current
                    '{' -> {
                        val close = pattern.indexOf('}', position)
                        val name = pattern.substring(position, pattern.indexOf(':', position))
                        val type = SlotType.valueOf(pattern.substring(position + name.length + 1, close).uppercase(java.util.Locale.ROOT))
                        position = close + 1
                        val next = Node(order, phrase)
                        // "ל{time:time}": the letter belongs to the first word of the slot.
                        current.forEach { (node, letters) -> node.slots += Slot(letters, name, type, next) }
                        current = setOf(At(next, ""))
                    }
                    ' ' -> {
                        val next = Node(order, phrase)
                        current = current.mapTo(LinkedHashSet()) { at ->
                            // A Hebrew letter that stands alone is joined to the next word.
                            if (at.letters.isEmpty() || at.letters.length == 1 && at.letters[0] in PREFIXES) at else { connect(at.node, at.letters, next); At(next, "") }
                        }
                    }
                    else -> {
                        val from = position - 1
                        while (position < pattern.length && pattern[position] !in "()[]{| ") position++
                        val run = pattern.substring(from, position)
                        // Nearly always there is one place to go on from.
                        current = if (current.size == 1) setOf(current.first().let { At(it.node, it.letters + run) }) else current.mapTo(LinkedHashSet()) { At(it.node, it.letters + run) }
                    }
                }
            }
            require(end == null) { "Missing $end in $pattern" }
            return done + current
        }
    }

    fun match(text: String, now: LocalDateTime, skip: Set<String> = emptySet()): Match? {
        val tokens = tokenize(text)
        if (tokens.isEmpty() || tokens.size > MAX_WORDS) return null
        var best: Match? = null

        /** [nodes] are all the places where the words so far may lead. Null is the beginning. */
        fun visit(nodes: Collection<Node>?, position: Int, values: Map<String, Any>, exact: Int, hasName: Boolean, textWords: Int, fixedEnd: Boolean = false) {
            if (position == tokens.size) {
                val phrase = nodes.orEmpty().filter { it.end && it.phrase.action !in skip }.minByOrNull { it.order }?.phrase ?: return
                val found = best
                if (found == null || exact > found.exactWords || exact == found.exactWords && textWords < found.textWords) {
                    best = Match(ActionCall(phrase.action, phrase.constants.mapValues { if (it.value == "*") text.trim() else it.value } + values.filterKeys { !it.startsWith('_') }), exact, hasName || textWords > 0 && fixedEnd, textWords)
                }
                return
            }
            val first = tokens[position].word
            val after = if (nodes == null) firstWords[first].orEmpty() else nodes.flatMapTo(LinkedHashSet()) { node -> node.words.filter { it.word == first }.map { it.next } }
            if (after.isNotEmpty()) visit(after, position + 1, values, exact + 1, hasName, textWords, fixedEnd = true)
            val slots = (if (nodes == null) firstSlots else nodes.sortedBy { it.order }.flatMap { it.slots })
                .filter { first.startsWith(it.prefix) && first.length > it.prefix.length }
            for ((_, same) in slots.groupBy { Triple(it.prefix, it.name, it.type) }) {
                val slot = same.first()
                // "ארוחת ערב ביום שישי": this evening is part of the name, not of the time.
                if (slot.type == SlotType.WHEN && tokens.getOrNull(position - 1)?.word in MEAL) continue
                val timed = slot.type == SlotType.WHEN || slot.type == SlotType.TIME
                if (timed && isTeen(tokens.getOrNull(position - 1)?.word, first)) continue
                val next = same.mapTo(LinkedHashSet()) { it.next }
                for (end in position + 1..tokens.size) {
                    if (timed && isTeen(tokens[end - 1].word, tokens.getOrNull(end)?.word)) continue
                    val words = listOf(first.drop(slot.prefix.length)) + tokens.subList(position + 1, end).map { it.word }
                    val from = tokens[position].start + slot.prefix.length
                    // A message goes out as it was written: "are you coming?" keeps its question mark, and an emoji stays.
                    val stop = if (end == tokens.size && slot.name == "message") maxOf(tokens[end - 1].end, text.trimEnd(' ', '.', '"', '”').length) else tokens[end - 1].end
                    val original = text.substring(from, stop).trimStart('-', ' ', '־')
                    // "כל יום ראשון" is every Sunday, and not every day at a time called Sunday.
                    if (slot.type == SlotType.TIME && "days" in values && namesWeekday(words)) continue
                    val value = slot.type.read(words, original, now) ?: continue
                    visit(
                        next, end, values + (slot.name to value), exact,
                        hasName || slot.type == SlotType.NAME,
                        textWords + if (slot.type == SlotType.TEXT || slot.type == SlotType.NAME) end - position else 0,
                    )
                }
            }
        }
        visit(null, 0, emptyMap(), 0, hasName = false, textWords = 0)
        return best
    }

    private companion object {
        const val MAX_WORDS = 40
        val MEAL = setOf("ארוחת", "ארוחות")
    }
}
