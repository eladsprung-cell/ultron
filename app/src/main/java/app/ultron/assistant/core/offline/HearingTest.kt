package app.ultron.assistant.core.offline

import app.ultron.assistant.core.command.tokenize
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.speech.AndroidSpeechToText
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.wake.AudioFeed
import app.ultron.assistant.core.wake.SAMPLE_RATE
import javax.inject.Inject
import kotlin.math.sqrt
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/** The sentences that the user reads aloud to compare the two recognizers. */
val TEST_SENTENCES: Map<Language, List<String>> = mapOf(
    Language.HEBREW to listOf(
        "תדליק את הפנס", "תשים טיימר לעשר דקות", "תעיר אותי מחר בשבע בבוקר", "תזכיר לי לקנות חלב בערב", "תוסיף ביצים ולחם לרשימת הקניות",
        "תפתח את המצלמה", "תנמיך את עוצמת הקול", "מה השעה עכשיו", "תשלח הודעה לאמא שאני בדרך", "תכבה את האור בסלון",
        "כמה זה שבע עשרה כפול שלוש", "תזכור שהחניה שלי בקומה מינוס שתיים", "איזה יום היום", "תקרא לי את ההודעות החדשות", "אני מגיע הביתה בעוד רבע שעה",
        "תודה רבה ונתראה מחר בצהריים", "אפשר לדחות את הפגישה ליום רביעי", "תפעיל מצב לילה טוב", "ספר לי משהו מעניין על הים", "תעצור את המוזיקה ותגביר את הבהירות",
    ),
    Language.ENGLISH to listOf(
        "turn on the flashlight", "set a timer for ten minutes", "wake me up tomorrow at seven in the morning", "remind me to buy milk this evening", "add eggs and bread to the shopping list",
        "open the camera", "turn down the volume", "what time is it now", "send a message to mom that I am on my way", "turn off the living room lights",
        "how much is seventeen times three", "remember that I parked on the second floor", "what day is it today", "read me my new messages", "I will be home in a quarter of an hour",
        "thank you very much and see you tomorrow at noon", "can we move the meeting to Wednesday", "start good night mode", "tell me something interesting about the sea", "stop the music and turn up the brightness",
    ),
)

/** How many words were wrong, missing or extra. */
internal fun wrongWords(right: String, heard: String): Int {
    val a = tokenize(right).map { it.word }
    val b = tokenize(heard).map { it.word }
    var row = IntArray(b.size + 1) { it }
    a.forEachIndexed { i, word ->
        val next = IntArray(b.size + 1)
        next[0] = i + 1
        b.forEachIndexed { j, other -> next[j + 1] = minOf(row[j] + if (word == other) 0 else 1, row[j + 1] + 1, next[j] + 1) }
        row = next
    }
    return row.last()
}

/** [androidRight] and [ultronRight]: the words that were heard give the same command as the sentence. Null for a sentence that is no command. */
data class Heard(val sentence: String, val android: String?, val ultron: String?, val androidRight: Boolean? = null, val ultronRight: Boolean? = null)

/** Percent of wrong words for each. Null when a recognizer gave nothing at all, so there is nothing to compare. */
data class Comparison(val count: Int, val android: Int?, val ultron: Int?, val commands: Int = 0, val androidRight: Int? = null, val ultronRight: Int? = null) {
    companion object {
        /** The numbers for the report. */
        fun reading(results: List<Heard>): app.ultron.assistant.core.Accuracy.Reading {
            val all = of(results)
            fun wrong(pick: (Heard) -> String?) = results.sumOf { wrongWords(it.sentence, pick(it).orEmpty()) }
            return app.ultron.assistant.core.Accuracy.Reading(results.size, results.sumOf { tokenize(it.sentence).size }, all.commands, all.android?.let { _ -> wrong { it.android } }, all.androidRight, all.ultron?.let { _ -> wrong { it.ultron } }, all.ultronRight)
        }

        fun of(results: List<Heard>): Comparison {
            val words = results.sumOf { tokenize(it.sentence).size }.coerceAtLeast(1)
            fun score(pick: (Heard) -> String?) = if (results.all { pick(it).isNullOrBlank() }) null else results.sumOf { wrongWords(it.sentence, pick(it).orEmpty()) } * 100 / words
            val commands = results.count { it.androidRight != null }
            return Comparison(results.size, score { it.android }, score { it.ultron }, commands, results.count { it.androidRight == true }.takeIf { commands > 0 && results.any { one -> !one.android.isNullOrBlank() } }, results.count { it.ultronRight == true }.takeIf { commands > 0 && results.any { one -> !one.ultron.isNullOrBlank() } })
        }
    }
}

/** Would the heard words have done the same thing? The times are read at the same moment, so they can be compared. */
internal fun app.ultron.assistant.core.command.CommandEngine.judged(heard: Heard, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Heard {
    val wanted = parse(heard.sentence, now).map { it.id to it.arguments }
    if (wanted.isEmpty()) return heard
    fun right(text: String?) = !text.isNullOrBlank() && parse(text, now).map { it.id to it.arguments } == wanted
    return heard.copy(androidRight = right(heard.android), ultronRight = right(heard.ultron))
}

/** Records one sentence and gives exactly the same sound to both recognizers. The sound is never saved. */
class SpeechComparison @Inject constructor(private val microphone: Microphone, private val local: LocalSpeech, private val android: AndroidSpeechToText) {
    suspend fun record(): List<ShortArray> {
        val pieces = mutableListOf<ShortArray>()
        var spoke = false
        var quiet = 0
        var noise = Float.MAX_VALUE
        microphone.sound().takeWhile { piece ->
            pieces += piece
            val loud = sqrt(piece.sumOf { it.toDouble() * it } / piece.size).toFloat()
            noise = minOf(noise, loud)
            if (loud > noise * 4 + 120) { spoke = true; quiet = 0 } else quiet += piece.size
            // Stops 1.3 seconds after the last word, or when nobody speaks.
            pieces.size * piece.size < SAMPLE_RATE * 15 && quiet < SAMPLE_RATE * if (spoke) 1.3 else 6.0
        }.collect { }
        return if (spoke) pieces else emptyList()
    }

    suspend fun compare(sentence: String, language: Language, sound: List<ShortArray>) =
        Heard(sentence, hear(android, language, sound), if (local.has(options(language, null))) hear(local, language, sound) else null)

    private fun options(language: Language, feed: AudioFeed?) = ListenOptions(if (language == Language.HEBREW) SpeechLanguage.HEBREW else SpeechLanguage.ENGLISH, language, 1, feed)

    private suspend fun hear(ears: SpeechToText, language: Language, sound: List<ShortArray>): String? = withTimeoutOrNull(20_000) {
        var text: String? = null
        val feed = AudioFeed(sound + List(15) { ShortArray(SAMPLE_RATE / 10) }).also { it.close() }
        ears.listen(options(language, feed)).collect { if (it is SpeechEvent.Final) text = it.text }
        text
    }
}
