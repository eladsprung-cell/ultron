package app.ultron.assistant.core.speech

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.offline.Microphone
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.wake.AudioFeed
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Detect automatically". Recognizers may ignore Android's request to switch languages, and then Hebrew comes
 * out as English words: "מה השעה" became "masha". So the sound is kept in memory for a moment. When the first
 * language gives something that is not a command, the same sound is heard again in the other language, and
 * the text that makes more sense wins. The sound is never saved.
 */
@Singleton
class BothLanguages @Inject constructor(@ApplicationContext context: Context, private val microphone: Microphone, private val commands: CommandEngine) {
    private val file by lazy { context.getSharedPreferences("speech", Context.MODE_PRIVATE) }

    /** Some recognizers take no sound from an app. Then there is nothing to hear twice. */
    @Volatile private var takesSound = true
    internal var sdk = Build.VERSION.SDK_INT

    /** The language of the last sentence is the best guess for the next one. */
    fun first(fallback: Language) = Language.entries.find { it.name == file.getString("last", null) } ?: fallback
    private fun remember(language: Language) = file.edit { putString("last", language.name) }

    fun listen(options: ListenOptions, one: (ListenOptions) -> Flow<SpeechEvent>): Flow<SpeechEvent> = flow {
        val first = first(options.fallback)
        if (options.continuous || !takesSound || sdk < Build.VERSION_CODES.TIRAMISU) return@flow one(options.copy(fallback = first)).collect { emit(it) }
        val feed = options.feed ?: AudioFeed(emptyList())
        var result: SpeechEvent? = null
        coroutineScope {
            val recording = if (options.feed != null) null else launch {
                try {
                    microphone.sound().takeWhile { feed.open }.collect(feed::add)
                } catch (_: SecurityException) {
                    feed.close()
                } catch (_: IllegalStateException) {
                    feed.close() // Another app holds the microphone.
                }
            }
            one(options.copy(language = first.only(), feed = feed)).collect { event ->
                if (event is SpeechEvent.Final || event is SpeechEvent.Cancelled || event is SpeechEvent.Failed) result = event else emit(event)
            }
            feed.close()
            recording?.cancel()
        }
        val sound = feed.heard()
        if (feed.refused) {
            takesSound = false
            ErrorLog.note("speech: takes no sound from an app")
        }
        // Without sound there is no second chance, so the recognizer opens the microphone itself.
        if (sound.isEmpty() && options.feed == null && result is SpeechEvent.Failed) return@flow one(options.copy(fallback = first)).collect { emit(it) }

        val mine = (result as? SpeechEvent.Final)?.text
        val nothing = (result as? SpeechEvent.Failed)?.error == SpeechError.NOTHING_HEARD
        val again = takesSound && (if (mine != null) !isCommand(mine) else nothing && someoneSpoke(sound))
        if (again) {
            val other = Language.entries.first { it != first }
            val replay = AudioFeed(sound.takeLast(REPLAY_PIECES) + List(SILENT_PIECES) { ShortArray(SILENT_PIECE) }).also { it.close() }
            var second: SpeechEvent? = null
            val inTime = withTimeoutOrNull(REPLAY_MILLIS) {
                one(options.copy(language = other.only(), feed = replay)).collect { if (it is SpeechEvent.Final || it is SpeechEvent.Cancelled) second = it }
                true
            }
            if (inTime == null || replay.refused) {
                // It waits for the microphone and not for our sound. Trying every time would only make Ultron slow.
                takesSound = false
                ErrorLog.note("speech: cannot hear the same sound twice")
            }
            val theirs = second
            if (theirs is SpeechEvent.Cancelled || theirs is SpeechEvent.Final && (mine == null || isCommand(theirs.text) || sense(theirs.text) > sense(mine))) result = theirs
        }
        (result as? SpeechEvent.Final)?.let { said -> Language.dominant(said.text)?.let(::remember) }
        result?.let { emit(it) }
    }

    private suspend fun isCommand(text: String) = commands.think { parse(text) }.isNotEmpty()
    private fun Language.only() = if (this == Language.HEBREW) SpeechLanguage.HEBREW else SpeechLanguage.ENGLISH

    private companion object {
        const val REPLAY_MILLIS = 5_000L
        const val REPLAY_PIECES = 185
        /** A recognizer finishes a word only after some quiet. */
        const val SILENT_PIECES = 10
        const val SILENT_PIECE = 1_280
    }
}

/** Speech is much louder than the room around it. */
internal fun someoneSpoke(sound: List<ShortArray>): Boolean {
    val loudness = sound.map { piece -> kotlin.math.sqrt(piece.sumOf { it.toDouble() * it } / piece.size.coerceAtLeast(1)) }.sorted()
    return loudness.isNotEmpty() && loudness.last() > 150 && loudness.last() > 3 * loudness[loudness.size / 4]
}

/** How much a text looks like a real sentence, from 0 to 1.5. Sounds of another language become names and rare words. */
internal fun sense(text: String): Double {
    val words = text.lowercase().split(Regex("""[^\p{L}']+""")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return 0.0
    val known = words.count { word -> word in COMMON || word.length > 3 && word[0] in "והבלשכמ" && word.drop(1) in COMMON }
    return known.toDouble() / words.size + if (words.first() in STARTS) 0.5 else 0.0
}

private fun words(text: String) = text.trim().split(Regex("""\s+""")).toSet()

/** Words that open a question or a request. */
private val STARTS = words(
    """what what's whats who who's where when why how which is are can could do does did will would should tell explain write give show find help
    מה מהו מהי מהם מי איפה היכן מתי למה מדוע איך כמה איזה איזו אילו האם אפשר תגיד תגידי ספר ספרי תספר תספרי תסביר תסבירי הסבר תכתוב תכתבי כתוב תן תני תראה תראי תמצא תמצאי תעזור תעזרי יש אני""",
)

private val COMMON = STARTS + words(
    """the a an of to in on at for from with and or but not it its this that these those there here i i'm you your my me we our they their he she his was were be been has have had
    about more most some any all much many best good new day today tomorrow time people world between than then if because please make get go know think want need like word story joke
    של את על אל עם אם או אבל כי לא כן זה זאת זו אלה הוא היא הם הן אתה אנחנו לי לך לו לה לנו להם שלי שלך שלו שלה היה הייתה היו יהיה תהיה להיות אין גם רק עוד יותר הכי מאוד כל כמו בין לפני אחרי
    היום מחר אתמול עכשיו פה שם בבקשה צריך צריכה רוצה יכול יכולה אומר אומרים קוראים עושים אנשים עולם טוב טובה חדש חדשה דבר דברים משהו סיפור בדיחה מילה שנה שנים זמן""",
)
