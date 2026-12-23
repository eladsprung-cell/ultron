package app.ultron.assistant.core.dictation

import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.OpenGate
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DictationProblem { NO_FIELD, PASSWORD, REFUSED, NO_MICROPHONE, NO_ACCESSIBILITY, SPEECH }

data class DictationState(
    val open: Boolean = false,
    val listening: Boolean = false,
    /** What is being said right now, for apps where it cannot be shown in the field. */
    val partial: String = "",
    val problem: DictationProblem? = null,
    val speechError: SpeechError? = null,
)

/** Writes what the user says into the text field they are in. */
@Singleton
class Dictation @Inject constructor(
    private val fields: TextFields,
    private val ears: SpeechToText,
    private val settings: SettingsStore,
    private val wake: Wake,
    private val permissions: PermissionManager,
    @param:MainScope private val scope: CoroutineScope,
    private val gate: Gate = OpenGate,
) {
    private val mutable = MutableStateFlow(DictationState())
    val state: StateFlow<DictationState> = mutable
    /** Set by the bar. Sending belongs to the action registry, which asks when it is not a clear case. */
    var onSend: () -> Unit = {}

    private val dictated = DictatedText()
    private val pauses = PauseFinder()
    /** Exactly what stands in the field from this dictation, the words being said included. */
    private var shown = ""
    private var app = ""
    /** Words of the current sentence that already stand in the field and no longer belong to this dictation. */
    private var alreadyThere = 0
    private var writtenNow = ""
    private var job: Job? = null
    var clock: () -> Long = System::currentTimeMillis
    /** What stops dictation from starting, or null. */
    var blocked: () -> DictationProblem? = {
        when {
            !permissions.isGranted(AppPermission.ACCESSIBILITY) -> DictationProblem.NO_ACCESSIBILITY
            !permissions.isGranted(AppPermission.MICROPHONE) -> DictationProblem.NO_MICROPHONE
            else -> null
        }
    }

    /** What was dictated and is now being sent. Given once. */
    fun takeSent(): String? = ready.also { ready = null }
    private var ready: String? = null

    fun start() {
        ready = null
        if (gate.kids) return // A child must not write messages with Ultron.
        dictated.forget()
        shown = ""
        fields.restart()
        mutable.value = DictationState(open = true)
        listen()
    }

    fun listen() {
        val earlier = job
        // Stored before it runs, so that closing can always stop it.
        val new = scope.launch(start = CoroutineStart.LAZY) {
            earlier?.cancelAndJoin() // It gives the microphone back at its end, so the order matters.
            val problem = blocked() ?: when (val found = fields.read()) {
                FieldResult.None -> DictationProblem.NO_FIELD
                FieldResult.Secret -> DictationProblem.PASSWORD
                is FieldResult.Open -> null.also { app = found.state.app }
            }
            mutable.update { it.copy(problem = problem, speechError = null, partial = "") }
            if (problem != null) return@launch
            wake.testing.value = true // The wake word lets go of the microphone.
            mutable.update { it.copy(listening = true) }
            try {
                val now = settings.current()
                val fallback = if (AppLanguage.isHebrew()) Language.HEBREW else Language.ENGLISH
                var quiet = 0
                // A recognizer that cannot go on by itself is started again after every pause.
                while (state.value.listening) {
                    ears.listen(ListenOptions(now.speechLanguage, fallback, now.silenceSeconds, continuous = true)).collect { event ->
                        when (event) {
                            is SpeechEvent.Partial -> { quiet = 0; partial(event.text) }
                            is SpeechEvent.Final -> { quiet = 0; final(event.text) }
                            is SpeechEvent.Failed -> if (event.error == SpeechError.NOTHING_HEARD) {
                                quiet++
                            } else {
                                mutable.update { it.copy(problem = DictationProblem.SPEECH, speechError = event.error, listening = false) }
                            }
                            else -> Unit
                        }
                    }
                    if (quiet >= QUIET_TRIES) mutable.update { it.copy(listening = false) }
                    delay(50)
                }
            } finally {
                wake.testing.value = false
                mutable.update { it.copy(listening = false, partial = "") }
            }
        }
        job = new
        new.start()
    }

    fun pause() {
        // What was said until now stays, as text.
        val partial = state.value.partial
        job?.cancel()
        if (partial.isNotBlank()) scope.launch { final(partial) }
        mutable.update { it.copy(listening = false, partial = "") }
    }

    /** For the buttons of the bar. */
    fun edit(edit: Edit) { scope.launch { run(edit) } }

    fun close() {
        pause()
        mutable.value = DictationState()
    }

    private suspend fun partial(text: String) {
        pauses.heard(text, clock())
        mutable.update { it.copy(partial = text) }
        if (!fields.live) return
        val before = beforeDictation() ?: return
        if (alreadyThere > 0) return
        // A command word is not shown as text while it is still being said.
        val sure = DictationParser.parse(text).takeWhile { it is Edit.Say }.joinToString(" ") { (it as Edit.Say).text }
        if (write(dictated.with(sure, before))) writtenNow = sure
    }

    private suspend fun final(text: String) {
        mutable.update { it.copy(partial = "") }
        beforeDictation() ?: return // Notices whether the field changed under this sentence.
        val rest = if (alreadyThere == 0) text else text.split(' ').drop(alreadyThere).joinToString(" ")
        alreadyThere = 0
        writtenNow = ""
        val stops = pauses.take()
        for (edit in DictationParser.parse(rest, if (rest == text) stops else emptySet())) if (!run(edit)) return
    }

    private suspend fun run(edit: Edit): Boolean {
        val before = beforeDictation() ?: return false
        dictated.apply(edit, before)
        if (!write(dictated.text)) return false
        when (edit) {
            Edit.Done -> close()
            Edit.Send -> { ready = dictated.text; pause(); onSend() }
            else -> return true
        }
        return false
    }

    /** What stands in the field in front of the dictated text, or null when writing is not possible now. */
    private suspend fun beforeDictation(): String? = when (val found = fields.read()) {
        FieldResult.None -> stop(DictationProblem.NO_FIELD)
        FieldResult.Secret -> stop(DictationProblem.PASSWORD)
        is FieldResult.Open -> {
            val before = found.state.before
            when {
                found.state.app != app -> stop(DictationProblem.NO_FIELD)
                before.endsWith(shown) -> before.dropLast(shown.length)
                // Some apps change capital letters or kinds of spaces.
                before.length >= shown.length && same(before.takeLast(shown.length), shown) -> before.dropLast(shown.length)
                else -> {
                    // The user moved the cursor, typed, or sent the message. Go on from here, and leave what is there alone.
                    dictated.forget()
                    shown = ""
                    alreadyThere = writtenNow.split(' ').count(String::isNotEmpty)
                    before
                }
            }
        }
    }

    private fun same(a: String, b: String) = a.replace('\u00A0', ' ').equals(b.replace('\u00A0', ' '), ignoreCase = true)

    private fun stop(problem: DictationProblem): String? {
        mutable.update { it.copy(problem = problem, listening = false) }
        job?.cancel()
        return null
    }

    private suspend fun write(wanted: String): Boolean {
        val same = shown.commonPrefixWith(wanted).length
        if (!fields.change(shown.length - same, wanted.substring(same))) {
            mutable.update { it.copy(problem = DictationProblem.REFUSED, listening = false) }
            job?.cancel()
            return false
        }
        shown = wanted
        return true
    }

    private companion object { const val QUIET_TRIES = 3 }
}
