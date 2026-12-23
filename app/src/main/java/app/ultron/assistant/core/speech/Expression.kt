package app.ultron.assistant.core.speech

/** One breath of a sentence, with its own speed, height and loudness, and the silence after it. */
data class Phrase(val text: String, val rate: Float = 1f, val pitch: Float = 1f, val gain: Float = 1f, val pause: Int = 0)

enum class Tone(val rate: Float, val pitch: Float) { PLAIN(1f, 1f), CALM(0.96f, 0.98f), GLAD(1.04f, 1.05f), EXCITED(1.09f, 1.1f), SORRY(0.92f, 0.94f), JOKING(1.02f, 1.06f) }

/**
 * Says a sentence with feeling. Android does not say that voices understand marks such as SSML, so a
 * sentence is said in parts, and each part gets a speed and a pitch, which every voice has to know.
 */
object Expression {
    private val SORRY = Regex("""\b(?:sorry|unfortunately|could not|couldn'?t|cannot|can'?t|failed|did not work|i am afraid)\b|מצטער|לצערי|לא הצלחתי|לא הצליח|אי אפשר|נכשל""", RegexOption.IGNORE_CASE)
    private val EXCITED = Regex("""\b(?:congratulations|congrats|happy birthday|new level|record|amazing|well done)\b|מזל טוב|יום הולדת שמח|כל הכבוד|שיא חדש|רמה חדשה|מדהים""", RegexOption.IGNORE_CASE)
    private val GLAD = Regex("""\b(?:great|good news|perfect|welcome|good morning|glad|happy to|nice)\b|מעולה|חדשות טובות|מצוין|ברוכים|בוקר טוב|שמח ל|בכיף|יופי""", RegexOption.IGNORE_CASE)
    private val JOKING = Regex("""\b(?:just kidding|joke|haha|knock knock)\b|סתם,|בצחוק|בדיחה|חחח""", RegexOption.IGNORE_CASE)
    private val IMPORTANT = Regex("""\b(?:not|never|only|important|careful|warning|now|must)\b|\b[A-Z]{3,}\b|\d|(?<![א-ת])(?:לא|אף פעם|רק|חשוב|זהירות|שימו לב|עכשיו|חייב|חייבים)(?![א-ת])""")
    private val WHICH = Regex("""^(?:what|when|where|who|why|how|which|מה|מתי|איפה|מי|למה|איך|איזה|איזו|כמה|לאן|במה)(?![\p{L}])""", RegexOption.IGNORE_CASE)
    private val SENTENCE = Regex("""(?<=[.!?…])\s+""")
    private val BREATH = Regex("""(?<=[,;:–—])\s+""")

    fun tone(text: String): Tone = when {
        SORRY.containsMatchIn(text) -> Tone.SORRY
        EXCITED.containsMatchIn(text) || "!!" in text -> Tone.EXCITED
        JOKING.containsMatchIn(text) -> Tone.JOKING
        GLAD.containsMatchIn(text) || text.trimEnd().endsWith('!') -> Tone.GLAD
        else -> Tone.PLAIN
    }

    /** Every sentence has its own feeling, unless [only] sets one for all of them. */
    fun phrases(text: String, only: Tone? = null): List<Phrase> {
        val said = text.trim().split(SENTENCE).filter { it.any(Char::isLetterOrDigit) }
        val all = said.flatMapIndexed { s, sentence ->
            val asks = sentence.trimEnd('"', '\'', ')', ' ').endsWith('?')
            val tone = only ?: tone(sentence)
            val parts = breaths(sentence)
            parts.mapIndexed { i, part ->
                val last = i == parts.lastIndex
                val strong = parts.size + said.size > 2 && IMPORTANT.containsMatchIn(part)
                // A question that asks for yes or no rises more than one that begins with "what".
                val height = if (!asks) 1f else if (!last) 1.02f else if (WHICH.containsMatchIn(sentence)) 1.04f else 1.09f
                // The end of a joke waits a moment, and then comes slowly.
                val joke = tone == Tone.JOKING && last && s == said.lastIndex && parts.size + said.size > 2
                Phrase(
                    part, tone.rate * (if (strong) 0.95f else 1f) * (if (joke) 0.93f else 1f), tone.pitch * height * (if (strong) 1.02f else 1f), if (strong) 1.18f else 1f,
                    if (last) (if (s == said.lastIndex) 0 else 220) else if (tone == Tone.JOKING && i == parts.lastIndex - 1) 260 else 90,
                )
            }
        }
        return all.ifEmpty { listOf(Phrase(text)) }
    }

    /** Cut only where both sides are long enough. A short piece alone sounds chopped, and "3, 4 and 5" is one breath. */
    private fun breaths(sentence: String): List<String> {
        val made = mutableListOf<String>()
        sentence.split(BREATH).forEach { part -> if (made.isNotEmpty() && (short(made.last()) || short(part))) made[made.lastIndex] = "${made.last()} $part" else made += part }
        return made
    }
    private fun short(text: String) = text.length < 14 || text.count { it == ' ' } < 2
}
