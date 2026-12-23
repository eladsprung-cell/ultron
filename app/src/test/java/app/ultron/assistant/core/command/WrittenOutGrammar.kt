package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime

/** Writes out every sentence in one big tree. Slow and simple, so it is the judge of [Grammar] in the tests. */
internal class WrittenOutGrammar(phrases: List<Phrase>) {
    private class Slot(val prefix: String, val name: String, val type: SlotType, val next: Node = Node())
    private class Node {
        val words = HashMap<String, Node>(4)
        var slots = emptyList<Slot>()
        var phrase: Phrase? = null
    }

    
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

    fun match(text: String, now: LocalDateTime, skip: Set<String> = emptySet()): Grammar.Match? {
        val tokens = tokenize(text)
        if (tokens.isEmpty() || tokens.size > MAX_WORDS) return null
        var best: Grammar.Match? = null

        fun visit(node: Node, position: Int, values: Map<String, Any>, exact: Int, hasName: Boolean, textWords: Int, fixedEnd: Boolean = false) {
            if (position == tokens.size) {
                val phrase = node.phrase?.takeIf { it.action !in skip } ?: return
                val found = best
                if (found == null || exact > found.exactWords || exact == found.exactWords && textWords < found.textWords) {
                    best = Grammar.Match(ActionCall(phrase.action, phrase.constants.mapValues { if (it.value == "*") text.trim() else it.value } + values.filterKeys { !it.startsWith('_') }), exact, hasName || textWords > 0 && fixedEnd, textWords)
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
