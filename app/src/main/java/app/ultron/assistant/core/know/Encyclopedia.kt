package app.ultron.assistant.core.know

import java.util.zip.GZIPInputStream

/**
 * The opening sentences of the best known Wikipedia articles, for questions without internet: 50,000 in Hebrew and 40,000 in
 * simple English. Made by tools/encyclopedia from Wikimedia's copy of November 2023 (CC BY-SA). Read from the file each time,
 * so it takes no memory. The best known article comes first, so the first one that fits is the one that is usually meant.
 */
object Encyclopedia {
    /** [other] is a second person with the same surname, who may have been meant. */
    data class Entry(val title: String, val text: String, val other: String? = null)

    private const val MARKS = "\"״׳'’?!.,"
    private val AFTER = Regex(" \\([^)]*\\)$")
    private val IS = Regex(" (?:is|are|was|were|הוא|היא|הם|הן|היה|הייתה|היו|הינו|הינה) ")

    /** Something in front of the user, or their own. No book knows that. */
    private val HERE = Regex("^(?:it|this|that|these|those|he|she|they|you|me|here|there|calling|going on|happening|wrong|new)$|^(?:my|your|our|this|that) | (?:this|that|here|now|today)$|^(?:הוא|היא|הם|אתה|את|אני|זה|זאת|פה|כאן|קורה|נשמע)$| (?:הזה|הזאת|הזו|האלה|שלי|שלך|שלנו|פה|כאן|עכשיו|היום)$")

    /** Without marks, vowels and capitals. It runs for every article, so it uses no Regex. */
    private fun plain(text: String) = buildString(text.length) {
        for (letter in text) when {
            letter == '־' || letter == '-' || letter == '–' || letter.isWhitespace() -> if (isNotEmpty() && last() != ' ') append(' ')
            letter in '\u0591'..'\u05c7' || letter in MARKS -> Unit
            else -> append(letter.lowercaseChar())
        }
    }.trim()

    /** What was said, and the same without "the" or as one instead of many. */
    private fun forms(topic: String, hebrew: Boolean): Set<String> {
        val said = plain(topic)
        if (hebrew) return setOfNotNull(said, said.takeIf { it.startsWith("ה") && it.length > 3 }?.drop(1))
        val bare = said.removePrefix("the ").removePrefix("an ").removePrefix("a ")
        return setOfNotNull(
            said, bare, bare.takeIf { it.length > 3 && it.endsWith("s") }?.dropLast(1),
            bare.takeIf { it.length > 4 && it.endsWith("es") }?.dropLast(2), bare.takeIf { it.length > 4 && it.endsWith("ies") }?.let { it.dropLast(3) + "y" },
        )
    }

    /** Reads a whole file, so never on the main thread. */
    fun find(topic: String): Entry? {
        val hebrew = topic.any { it in 'א'..'ת' }
        val wanted = forms(topic, hebrew)
        val first = wanted.first()
        if (first.length < 2 || HERE.containsMatchIn(first)) return null
        val one = ' ' !in first
        var best: Entry? = null
        var rank = Int.MAX_VALUE
        var other: String? = null
        val file = javaClass.getResourceAsStream(if (hebrew) "/wiki_he.gz" else "/wiki_en.gz") ?: return null
        GZIPInputStream(file.buffered(), 1 shl 16).bufferedReader().useLines { lines ->
            for (line in lines) {
                val tab = line.indexOf('\t')
                val name = plain(line.substring(0, tab))
                val fits = when {
                    name == first -> 0
                    name in wanted -> 1
                    rank > 2 && line[tab - 1] == ')' && plain(line.substring(0, tab).replace(AFTER, "")) in wanted -> 2
                    // "Einstein". The name of a place or a thing that only ends with the word is not meant.
                    rank >= 3 && one && name.endsWith(" $first") && isPerson(line, tab) -> 3
                    rank > 4 && line.indexOf(first.substringBefore(' '), tab, ignoreCase = true).let { it in 0..tab + 60 } && isSubject(line, tab, wanted) -> 4
                    else -> continue
                }
                if (fits == 3 && rank == 3) other = other ?: line.substring(0, tab)
                if (fits < rank) { rank = fits; best = Entry(line.substring(0, tab), line.substring(tab + 1)) }
                if (fits == 0) break
            }
        }
        return if (rank == 3) best?.copy(other = other) else best
    }

    private fun isPerson(line: String, tab: Int) = PERSON.containsMatchIn(line.substring(tab + 1).take(160))
    private val PERSON = Regex(" (?:was|is) an? .{0,60}(?:er|or|ist|ian|man|poet|king|queen|president|pilot|chef|general)\\b| (?:היה|הייתה|הוא|היא) (?!עיר|כפר|מושב|קיבוץ|שיר|אלבום|סרט|חברה|מועדון|ספר|רחוב|תחנ)")

    /** "Photosynthesis, also called ... is": one of the other names of the same thing. */
    private fun isSubject(line: String, tab: Int, wanted: Set<String>): Boolean {
        val text = line.substring(tab + 1)
        val subject = " " + plain(text.substring(0, IS.find(text)?.range?.first ?: return false)) + " "
        return subject.length < 70 && wanted.any { subject.startsWith(" $it ") || subject.contains(" or $it ") || subject.contains(" או $it ") || subject.contains(" called $it ") || subject.contains(" נקראת $it ") || subject.contains(" נקרא $it ") }
    }
}
