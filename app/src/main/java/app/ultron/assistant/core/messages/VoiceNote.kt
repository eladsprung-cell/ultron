package app.ultron.assistant.core.messages

import app.ultron.assistant.core.ErrorLog
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.media.AudioManager
import android.view.WindowManager
import app.ultron.assistant.core.dictation.Spot
import app.ultron.assistant.core.dictation.spot
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The chat app on the screen, reduced to what recording needs. Tests replace it with a pretend WhatsApp. */
interface RecorderScreen {
    fun app(): String?
    fun spots(): List<Spot>
    fun fieldText(): String?
    fun press(spot: Spot): Boolean
    /**
     * Holds a button and slides up, which locks the recording. Letting go of a recording that is not
     * locked would send it, so the finger stays down until [locked] is true, and otherwise slides away to cancel.
     */
    suspend fun holdAndLock(spot: Spot, locked: () -> Boolean): Boolean
    fun open(app: ChatApp, to: Recipient): Boolean
    fun inCall(): Boolean
}

/** Buttons of the voice recorder in WhatsApp and Telegram, in both languages. Nothing else is ever pressed. */
object RecorderButtons {
    private fun Spot.says(words: Regex) = enabled && right > left && (words.containsMatchIn(label) || words.containsMatchIn(id.replace('_', ' ')))
    private val MIC = Regex("""voice[ -]?(?:note|message)|record voice|hold to record|הודעה קולית|הקלטת? (?:קול|הודעה)|הקלט""", RegexOption.IGNORE_CASE)
    private val PAUSE = Regex("""\bpause\b|השהה|השהיה|השהיית""", RegexOption.IGNORE_CASE)
    private val PLAY = Regex("""\bplay\b|^ניגון|הפעל(?:ה|ת)?(?: |$)|השמע""", RegexOption.IGNORE_CASE)
    private val DELETE = Regex("""\bdelete\b|\bdiscard\b|\btrash\b|\bcancel\b|מחק|מחיק[הת]|ביטול|בטל""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""^\d{1,2}:\d{2}(?:[.,:]\d+)?$|^\d{1,3} (?:seconds?|שניות|שנייה|שניה)$""")
    /** While recording, the send button may say "send voice message", which is no send button anywhere else. */
    private val SEND = Regex("""^(?:send|שליח[הת]|שלח|לשלוח)(?: |$)""", RegexOption.IGNORE_CASE)
    private val SEND_ID = Regex("""(?:^|_)send(?:_|$)""", RegexOption.IGNORE_CASE)
    private val NOT_SEND = Regex("""money|payment|gift|location|sticker|camera|attach|schedul|כסף|תשלום|מיקום|מתוזמן""", RegexOption.IGNORE_CASE)

    private fun low(all: List<Spot>) = all.maxOfOrNull { it.bottom }?.let { bottom -> all.filter { it.top > bottom * 6 / 10 } }.orEmpty()
    /** Some versions do not call their microphone a button. Then only the lowest row counts, because a voice message in the chat has the same words. */
    fun mic(all: List<Spot>) = low(all).filter { (it.clickable || it.bottom > all.maxOf(Spot::bottom) * 9 / 10) && it.says(MIC) && !PLAY.containsMatchIn(it.label) }.maxByOrNull { it.top }
    fun pause(all: List<Spot>) = low(all).filter { it.clickable && it.says(PAUSE) }.maxByOrNull { it.top }
    fun play(all: List<Spot>) = low(all).filter { it.clickable && it.says(PLAY) }.maxByOrNull { it.top }
    fun delete(all: List<Spot>) = low(all).filter { it.clickable && it.says(DELETE) }.maxByOrNull { it.top }
    fun timer(all: List<Spot>) = low(all).filter { TIME.matches(it.label.trim()) }.maxByOrNull { it.top }?.label
    fun send(all: List<Spot>): Spot? = low(all).filter {
        it.clickable && it.enabled && it.right > it.left && !NOT_SEND.containsMatchIn(it.id) && !NOT_SEND.containsMatchIn(it.label) &&
            (SEND.containsMatchIn(it.label.trim()) || SEND_ID.containsMatchIn(it.id))
    }.distinct().singleOrNull()

    /** The names that the app's programmers gave to the buttons, for the error report. Never what is written on the screen. */
    fun names(all: List<Spot>) = low(all).map { it.id }.filter { id -> id.isNotEmpty() && id.all { it in 'a'..'z' || it in 'A'..'Z' || it.isDigit() || it == '_' } }.distinct().takeLast(14).joinToString(",")

    /** Recording for sure: it can be sent and deleted, and the message field with its microphone is gone. */
    fun isRecording(all: List<Spot>) = send(all) != null && delete(all) != null && (timer(all) != null || pause(all) != null)
}

enum class NoteStep { IDLE, OPENING, RECORDING, PLAYING, DECIDE, DONE }
enum class NoteProblem { NO_SCREEN_CONTROL, NO_NUMBER, NOT_INSTALLED, WRONG_CHAT, NO_BUTTON, NOT_RECORDING, CALL, LEFT_APP, NOT_DELETED, TOO_LONG }
enum class NoteAnswer { FINISH, SEND, AGAIN, CANCEL }

data class NoteState(
    val step: NoteStep = NoteStep.IDLE,
    val app: ChatApp = ChatApp.WHATSAPP,
    val person: String = "",
    /** The words Ultron says into the recording. */
    val words: String? = null,
    /** After Ultron's voice was not good enough, the user says the words. */
    val speakYourself: Boolean = false,
    val problem: NoteProblem? = null,
    val sent: Boolean? = null,
)

/**
 * Makes a real voice message with the recorder of the chat app itself. The microphone belongs to that
 * app while it records. When anything looks different from what is expected, it deletes and stops.
 */
class VoiceNoteFlow(private val screen: RecorderScreen, private val say: suspend (String) -> Unit, private val hear: suspend () -> NoteAnswer?, private val show: (NoteState) -> Unit) {
    private class Stop(val problem: NoteProblem) : Exception() {
        override fun fillInStackTrace() = this
    }

    private lateinit var state: NoteState
    private lateinit var packages: List<String>

    private fun update(change: NoteState.() -> NoteState) {
        state = state.change()
        show(state)
    }

    private fun check() {
        if (screen.inCall()) throw Stop(NoteProblem.CALL)
        if (screen.app() !in packages) throw Stop(NoteProblem.LEFT_APP)
    }

    private suspend fun <T : Any> wait(millis: Long, problem: NoteProblem, find: () -> T?): T = withTimeoutOrNull(millis) {
        var found = find()
        while (found == null) {
            delay(200)
            if (screen.inCall()) throw Stop(NoteProblem.CALL)
            found = find()
        }
        found
    } ?: throw Stop(problem)

    /** Returns true only when the message was sent. [answers] brings what the user taps or says. */
    suspend fun run(app: ChatApp, to: Recipient, words: String?, answers: Channel<NoteAnswer>): Boolean {
        packages = app.packages
        state = NoteState(NoteStep.OPENING, app, to.name, words)
        show(state)
        var recording = false
        var sent = false
        var seen = emptyList<Spot>()
        try {
            if (screen.inCall()) throw Stop(NoteProblem.CALL)
            if (!screen.open(app, to)) throw Stop(NoteProblem.NOT_INSTALLED)
            var speak = words
            while (true) {
                var otherChat = false
                val mic = try {
                    wait(12_000, NoteProblem.NO_BUTTON) {
                        val all = screen.spots()
                        val button = if (screen.app() in packages && !RecorderButtons.isRecording(all)) RecorderButtons.mic(all) else null
                        otherChat = button != null && !isRightChat(all, to)
                        button.takeUnless { otherChat }
                    }
                } catch (stop: Stop) {
                    throw if (otherChat) Stop(NoteProblem.WRONG_CHAT) else stop
                }
                // A draft would hide the microphone, and it belongs to the user.
                if (!screen.fieldText().isNullOrBlank()) throw Stop(NoteProblem.NO_BUTTON)
                recording = true
                if (!screen.holdAndLock(mic) { screen.spots().also { seen = it }.let(RecorderButtons::isRecording) }) throw Stop(NoteProblem.NOT_RECORDING)
                wait(4_000, NoteProblem.NOT_RECORDING) { true.takeIf { RecorderButtons.isRecording(screen.spots()) } }
                update { copy(step = NoteStep.RECORDING) }

                if (speak != null) {
                    delay(400)
                    say(speak)
                    delay(400)
                } else if (record(answers) == NoteAnswer.CANCEL) {
                    recording = !delete()
                    if (recording) throw Stop(NoteProblem.NOT_DELETED)
                    return false
                }
                check()
                preview()
                update { copy(step = NoteStep.DECIDE) }
                when (listenTo(answers)) {
                    NoteAnswer.SEND -> {
                        check()
                        val all = screen.spots()
                        if (!RecorderButtons.isRecording(all) && RecorderButtons.play(all) == null) throw Stop(NoteProblem.NOT_RECORDING)
                        val button = RecorderButtons.send(all) ?: throw Stop(NoteProblem.NO_BUTTON)
                        if (!screen.press(button)) throw Stop(NoteProblem.NO_BUTTON)
                        recording = false
                        sent = true
                        return true
                    }
                    NoteAnswer.AGAIN -> {
                        if (!delete()) throw Stop(NoteProblem.NOT_DELETED)
                        recording = false
                        // The second time the user says the words.
                        speak = null
                        update { copy(step = NoteStep.OPENING, speakYourself = words != null) }
                        delay(500)
                    }
                    else -> {
                        if (!delete()) throw Stop(NoteProblem.NOT_DELETED)
                        recording = false
                        return false
                    }
                }
            }
        } catch (stop: Stop) {
            if (stop.problem == NoteProblem.NO_BUTTON || stop.problem == NoteProblem.NOT_RECORDING) {
                val now = seen.ifEmpty { screen.spots() }
                ErrorLog.note(
                    "voice message ${stop.problem} at ${state.step}: mic=${RecorderButtons.mic(now) != null} send=${RecorderButtons.send(now) != null} delete=${RecorderButtons.delete(now) != null} " +
                        "pause=${RecorderButtons.pause(now) != null} time=${RecorderButtons.timer(now) != null} draft=${!screen.fieldText().isNullOrBlank()} names=${RecorderButtons.names(now)}",
                )
            }
            update { copy(problem = stop.problem) }
            return false
        } finally {
            withContext(NonCancellable) {
                if (recording && !delete() && state.problem != NoteProblem.NOT_DELETED && screen.app() in packages) update { copy(problem = NoteProblem.NOT_DELETED) }
                update { copy(step = NoteStep.DONE, sent = sent) }
            }
        }
    }

    /** The title of the chat has to show the person. The link itself opens only the chat of this number. */
    private fun isRightChat(all: List<Spot>, to: Recipient): Boolean {
        val top = (all.maxOfOrNull { it.bottom } ?: return false) * 2 / 10
        val title = all.filter { it.top < top }.joinToString(" ") { it.label }
        val digits = to.number?.filter(Char::isDigit)?.takeLast(7)
        return title.contains(to.name, ignoreCase = true) || digits != null && digits.length == 7 && title.filter(Char::isDigit).contains(digits)
    }

    private suspend fun record(answers: Channel<NoteAnswer>): NoteAnswer {
        val answer = withTimeoutOrNull(MOST_MILLIS) {
            while (true) {
                val answer = answers.tryReceive().getOrNull()
                if (answer == NoteAnswer.FINISH || answer == NoteAnswer.CANCEL) return@withTimeoutOrNull answer
                check()
                if (!RecorderButtons.isRecording(screen.spots())) throw Stop(NoteProblem.NOT_RECORDING)
                delay(300)
            }
            @Suppress("UNREACHABLE_CODE") NoteAnswer.CANCEL
        }
        return answer ?: throw Stop(NoteProblem.TOO_LONG)
    }

    private suspend fun preview() {
        val pause = RecorderButtons.pause(screen.spots()) ?: return // Some versions have no preview.
        if (!screen.press(pause)) return
        update { copy(step = NoteStep.PLAYING) }
        val play = withTimeoutOrNull(3_000) {
            var found = RecorderButtons.play(screen.spots())
            while (found == null) { delay(200); found = RecorderButtons.play(screen.spots()) }
            found
        } ?: return
        screen.press(play)
    }

    /** The buttons work at once. Ultron starts to listen only after the preview ended, or it would hear the recording. */
    private suspend fun listenTo(answers: Channel<NoteAnswer>): NoteAnswer = coroutineScope {
        val ear = launch {
            while (RecorderButtons.play(screen.spots()) == null) delay(300)
            delay(500)
            hear()?.let { answers.trySend(it) }
        }
        try { decide(answers) } finally { ear.cancel() }
    }

    private suspend fun decide(answers: Channel<NoteAnswer>): NoteAnswer = withTimeoutOrNull(MOST_MILLIS) {
        while (true) {
            val answer = answers.tryReceive().getOrNull()
            if (answer != null && answer != NoteAnswer.FINISH) return@withTimeoutOrNull answer
            check()
            delay(200)
        }
        @Suppress("UNREACHABLE_CODE") NoteAnswer.CANCEL
    } ?: NoteAnswer.CANCEL

    private suspend fun delete(): Boolean {
        if (screen.app() !in packages) return false
        // Without a delete button, it only counts as gone when the idle microphone is back. A missed lock layout is not "deleted".
        val button = RecorderButtons.delete(screen.spots()) ?: return RecorderButtons.mic(screen.spots()) != null
        screen.press(button)
        return withTimeoutOrNull(3_000) {
            while (RecorderButtons.isRecording(screen.spots())) delay(200)
            true
        } == true
    }

    private companion object { const val MOST_MILLIS = 5 * 60_000L }
}

class AndroidRecorderScreen @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val screen: ScreenControl,
    private val sender: AndroidMessageSender,
) : RecorderScreen {
    private fun nodes() = screen.root?.everything().orEmpty()
    override fun app() = screen.root?.packageName?.toString()
    override fun spots() = nodes().map { it.spot() }
    override fun fieldText() = nodes().find { it.isEditable }?.let { if (it.isShowingHintText || it.text?.toString() == it.hintText?.toString()) "" else it.text?.toString() }
    override fun press(spot: Spot) = nodes().find { it.spot() == spot }?.let(screen::press) == true
    override fun inCall() = context.getSystemService(AudioManager::class.java).mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_RINGTONE || it == AudioManager.MODE_IN_COMMUNICATION }

    override fun open(app: ChatApp, to: Recipient): Boolean {
        val name = app.packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null } ?: return false
        val number = to.number?.let(sender::international) ?: return false
        return context.launch(chatLink(app, number, null).setPackage(name))
    }

    override suspend fun holdAndLock(spot: Spot, locked: () -> Boolean): Boolean {
        val service = screen.service ?: return false
        val x = (spot.left + spot.right) / 2f
        val y = (spot.top + spot.bottom) / 2f
        val height = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.height()
        // First holds for a moment, then moves up to the lock and lets go there.
        val still = Path().apply { moveTo(x, y); lineTo(x, y - 1) }
        val up = Path().apply { moveTo(x, y - 1); lineTo(x, y - height * 0.22f) }
        val hold = GestureDescription.StrokeDescription(still, 0, 700, true)
        suspend fun move(stroke: GestureDescription.StrokeDescription) = screen.gesture(service, GestureDescription.Builder().addStroke(stroke).build())
        if (!move(hold)) return false
        val lift = hold.continueStroke(up, 0, 500, true)
        if (!move(lift)) return false
        val top = y - height * 0.22f
        val sure = withTimeoutOrNull(3_000) { while (!locked()) delay(100); true } == true
        // To the side is where both apps cancel a recording. The side is the one away from the microphone.
        val away = if (x > context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.width() / 2) 0.05f else 0.95f
        val end = Path().apply {
            moveTo(x, top)
            if (sure) lineTo(x, top - 1) else { lineTo(x, y); lineTo(context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.width() * away, y) }
        }
        move(lift.continueStroke(end, 0, if (sure) 20 else 600, false))
        return sure
    }
}

private val SEND_WORDS = setOf("send", "send it", "ultron send", "yes send it", "תשלח", "תשלחי", "שלח", "שלחי", "לשלוח", "אולטרון תשלח", "כן תשלח")
private val AGAIN_WORDS = setOf("again", "record again", "try again", "שוב", "עוד פעם", "תקליט שוב", "מחדש", "להקליט שוב")
private val CANCEL_WORDS = setOf("cancel", "no", "delete", "delete it", "stop", "dont send", "ביטול", "תבטל", "תבטלי", "בטל", "לא", "תמחק", "תמחקי", "מחק", "אל תשלח", "אל תשלחי", "עצור", "תעצור")

internal fun noteAnswer(text: String): NoteAnswer? = when (text.lowercase().filter { it.isLetter() || it == ' ' }.trim()) {
    in SEND_WORDS -> NoteAnswer.SEND
    in AGAIN_WORDS -> NoteAnswer.AGAIN
    in CANCEL_WORDS -> NoteAnswer.CANCEL
    else -> null
}

/** Runs one voice message at a time, and keeps Ultron's own ears closed meanwhile. */
@Singleton
class VoiceNotes @Inject constructor(
    private val recorder: RecorderScreen,
    private val speaker: Speaker,
    private val wake: Wake,
    private val screen: ScreenControl,
    private val ears: SpeechToText,
    private val settings: SettingsStore,
    private val texts: SpokenTexts,
    @param:MainScope private val scope: CoroutineScope,
) {
    private val mutable = MutableStateFlow(NoteState())
    val state: StateFlow<NoteState> = mutable
    private var answers = Channel<NoteAnswer>(4)
    private var job: Job? = null

    fun start(app: ChatApp, to: Recipient, words: String?) {
        job?.cancel()
        answers = Channel(4)
        val channel = answers
        job = scope.launch {
            if (!screen.ready || to.number == null) {
                mutable.value = NoteState(NoteStep.DONE, app, to.name, words, problem = if (screen.ready) NoteProblem.NO_NUMBER else NoteProblem.NO_SCREEN_CONTROL, sent = false)
                return@launch
            }
            wake.testing.value = true
            try {
                VoiceNoteFlow(recorder, { text -> speaker.say(text); delay(300); speaker.awaitQuiet() }, ::hear) { mutable.value = it }.run(app, to, words, channel)
            } finally {
                wake.testing.value = false
            }
        }
    }

    /** Waits for one of a few exact words. Everything else is ignored. */
    private suspend fun hear(): NoteAnswer? {
        repeat(3) {
            val now = settings.current()
            var answer: NoteAnswer? = null
            ears.listen(ListenOptions(now.speechLanguage, texts.screenLanguage, now.silenceSeconds)).collect { event ->
                if (event is SpeechEvent.Final) answer = noteAnswer(event.text)
                if (event is SpeechEvent.Cancelled) answer = NoteAnswer.CANCEL
            }
            answer?.let { return it }
            delay(500)
        }
        return null
    }

    fun answer(answer: NoteAnswer) { answers.trySend(answer) }
    fun close() {
        job?.cancel()
        mutable.value = NoteState()
    }
}
