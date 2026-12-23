package app.ultron.assistant.core.game

import app.ultron.assistant.core.action.LocalizedText

/** One question. The first answer of each language is the one that is told. [ai]: made by the AI just now, so it can be wrong. */
class Trivia(val question: LocalizedText, val hebrew: List<String>, val english: List<String>, val ai: Boolean = false) {
    val answer get() = LocalizedText(hebrew.first(), english.first())
    val answers get() = hebrew + english
}

class Card(val level: Level, val dare: Boolean, val text: LocalizedText)

/** Something to guess. What is in neither list is a no. */
class Thing(val hebrew: List<String>, val english: List<String>, val yes: Set<String>, val maybe: Set<String>) {
    val name get() = LocalizedText(hebrew.first(), english.first())
}

/** A question about a [Thing], and the words by which a player's own question is recognized. */
class Trait(val id: String, val question: LocalizedText, val words: Regex)

enum class Level(val title: LocalizedText) {
    FAMILY(LocalizedText("משפחה", "Family")), FRIENDS(LocalizedText("חברים", "Friends")), SPICY(LocalizedText("נועז", "Spicy"))
}

/** Everything the games need is inside the app, so they work without the internet. The files explain their own format. */
object GameData {
    private fun rows(name: String, columns: Int = 0) = checkNotNull(javaClass.classLoader?.getResource("games/$name.txt")) { "Missing game file: $name" }
        .readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { row -> row.split('|', limit = columns).map(String::trim) }
    private fun String.options() = split('/').map(String::trim).filter(String::isNotEmpty)

    val trivia by lazy { rows("trivia").map { (english, answers, hebrew, hebrewAnswers) -> Trivia(LocalizedText(hebrew, english), hebrewAnswers.options(), answers.options()) } }
    val cards by lazy { rows("cards").map { (kind, english, hebrew) -> Card(when (kind.substringBefore(' ')) { "F" -> Level.FAMILY; "FR" -> Level.FRIENDS; else -> Level.SPICY }, kind.endsWith("dare"), LocalizedText(hebrew, english)) } }
    val traits by lazy { rows("traits", 4).map { (id, english, hebrew, words) -> Trait(id, LocalizedText(hebrew, english), Regex(words.replace(" or ", "|"), RegexOption.IGNORE_CASE)) } }
    val things by lazy {
        rows("things").map { (english, hebrew, traits) ->
            val all = traits.split(' ').filter(String::isNotEmpty)
            Thing(hebrew.options(), english.options(), all.filter { !it.startsWith("?") }.toSet(), all.filter { it.startsWith("?") }.map { it.drop(1) }.toSet())
        }
    }
}
