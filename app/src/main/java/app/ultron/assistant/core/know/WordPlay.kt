package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText

/** Small things with words: numbers of Hebrew letters, Morse, opposites and the sounds of animals. */
object WordPlay {
    private val LETTERS = "אבגדהוזחטיכלמנסעפצקרשת".toList().zip(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400)).toMap() + mapOf('ך' to 20, 'ם' to 40, 'ן' to 50, 'ף' to 80, 'ץ' to 90)
    /** The usual way, where a final letter counts like the ordinary one. Null without Hebrew letters. */
    fun gematria(text: String): Int? = text.mapNotNull(LETTERS::get).takeIf { it.isNotEmpty() }?.sum()

    private val MORSE = ("A.- B-... C-.-. D-.. E. F..-. G--. H.... I.. J.--- K-.- L.-.. M-- N-. O--- P.--. Q--.- R.-. S... T- U..- V...- W.-- X-..- Y-.-- Z--.. " +
        "0----- 1.---- 2..--- 3...-- 4....- 5..... 6-.... 7--... 8---.. 9----. " +
        "א.- ב-... ג--. ד-.. ה--- ו. ז--.. ח.... ט..- י.. כ-.- ל.-.. מ-- נ-. ס-.-. ע.--- פ.--. צ.-- ק--.- ר.-. ש... ת- ך-.- ם-- ן-. ף.--. ץ.--").split(' ').associate { it[0] to it.drop(1) }
    /** Null when something in it has no Morse sign. */
    fun morse(text: String): String? = text.trim().uppercase().split(Regex("\\s+")).map { word -> word.map { MORSE[it] ?: return null }.joinToString(" ") }.joinToString(" / ")

    private val rows by lazy { checkNotNull(javaClass.classLoader?.getResource("words.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line -> line.split('|').map(String::trim) } }
    private fun plain(word: String) = word.trim().trim('?', '.', '!', '"').lowercase()
    /** Words for the quizzes: the English ones that count as right, and the Hebrew one. */
    fun english(): List<Pair<List<String>, String>> = rows.filter { it[0] == "en" }.map { row -> row[1].split(',').map(String::trim) to row[2] }
    /** Pairs of opposites, as an English and a Hebrew word with its opposite. */
    fun pairs(): List<Pair<LocalizedText, LocalizedText>> = rows.filter { it[0] == "opp" }.map { LocalizedText(it[3], it[1]) to LocalizedText(it[4], it[2]) }

    fun opposites(word: String): List<String> = plain(word).let { said -> rows.filter { it[0] == "opp" }.flatMap { row -> listOf(row[1] to row[2], row[2] to row[1], row[3] to row[4], row[4] to row[3]) }.filter { it.first == said }.map { it.second }.distinct() }
    /** The English and the Hebrew sound. */
    fun sound(animal: String): Pair<String, String>? = plain(animal).removePrefix("a ").removePrefix("an ").removePrefix("the ").let { said -> rows.firstOrNull { it[0] == "snd" && (it[1] == said || it[3] == said || it[3] == said.removePrefix("ה")) } }?.let { it[2] to it[4] }
    fun anySound(): List<String> = rows.filter { it[0] == "snd" }.random().drop(1)
}
