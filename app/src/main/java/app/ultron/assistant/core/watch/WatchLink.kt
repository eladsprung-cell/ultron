package app.ultron.assistant.core.watch

import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.di.MainScope
import app.ultron.watchlink.FromWatch
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch
import app.ultron.watchlink.WatchLine
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where an answer to something said on the watch is read aloud. */
enum class WatchVoice { WATCH, PHONE, OFF }

/** Sends one message to one watch. A watch that went away is no error. */
fun interface WatchNet { suspend fun send(node: String, path: String, bytes: ByteArray) }

/** Shows the open question on the phone, for a watch that may not answer it. */
fun interface PhoneScreen { fun show() }

/**
 * The phone's side of the watch app. The watch only sends the user's words. They go through the same engine, registry
 * and questions as everything else. The watch gets only what belongs to its own request, never the rest of the chat.
 */
@Singleton
class WatchLink @Inject constructor(
    private val engine: ChatEngine,
    private val actions: ActionRegistry,
    private val settings: SettingsStore,
    private val speaker: Speaker,
    private val texts: SpokenTexts,
    private val net: WatchNet,
    private val screen: PhoneScreen,
    @param:MainScope private val scope: CoroutineScope,
) {
    /** One request of the watch: [turn] is its number in the engine. */
    private class Talk(val node: String, val id: Long, val sure: Boolean, val turn: Int, val language: Language)
    private var talk: Talk? = null
    private var following: Job? = null

    private val hebrew get() = texts.screenLanguage == Language.HEBREW

    /** Handles one message and returns what the watch gets back at once. While this runs, Google keeps the app awake. */
    suspend fun receive(node: String, path: String, bytes: ByteArray?): ByteArray = scope.async { handle(node, path, bytes).bytes() }.await()

    private suspend fun handle(node: String, path: String, bytes: ByteArray?): ToWatch {
        val said = FromWatch.read(bytes)
        val refused = when {
            !settings.current().watchOn -> Phase.OFF
            actions.kids -> Phase.KIDS
            else -> null
        }
        if (said == null || refused != null) return ToWatch(said?.id ?: 0, refused ?: Phase.READY, hebrew = hebrew)
        when (path) {
            WatchLine.SAY -> say(node, said)
            WatchLine.ANSWER -> answer(node, said)
            WatchLine.STOP -> if (mine(node)) { engine.stop(); speaker.stop() }
        }
        // Until there is an answer or a question, but never longer than the watch waits.
        if (path == WatchLine.SAY || path == WatchLine.ANSWER) withTimeoutOrNull(HOLD_MILLIS) { engine.state.first { !it.working || it.question != null } }
        return ToWatch(said.id, Phase.READY, hebrew = hebrew)
    }

    private fun mine(node: String) = talk?.let { it.node == node && it.turn == engine.turns } == true

    private fun say(node: String, said: FromWatch) {
        if (said.text.isBlank()) return
        val ours = mine(node) && engine.state.value.question != null
        // Words can be a yes too. A watch that may not say yes cannot say it in words either.
        if (ours && !said.sure) { following?.cancel(); engine.stop() }
        val turn = engine.fromWatch(said.text, sure = said.sure, answers = ours && said.sure)
        follow(Talk(node, said.id, said.sure, turn, Language.dominant(said.text) ?: texts.screenLanguage))
    }

    private fun answer(node: String, said: FromWatch) {
        val question = engine.state.value.question ?: return
        // An old question, or one that the watch never showed.
        if (!mine(node) || said.question != System.identityHashCode(question)) return
        val option = said.option.takeIf { it >= 0 }
        // A no needs no proof. A yes does.
        if (option != null && !said.sure) return
        if (option != null && option >= maxOf(1, question.options.size)) return
        engine.answerQuestion(option)
    }

    private fun follow(new: Talk) {
        following?.cancel()
        talk = new
        following = scope.launch {
            var shown = false
            withTimeoutOrNull(FOLLOW_MILLIS) {
                engine.state.map { it to step(new, it) }.transformWhile { (state, step) ->
                    // Something else was asked on the phone meanwhile. That is not for the watch.
                    if (engine.turns != new.turn) { emit(ToWatch(new.id, Phase.READY, hebrew = hebrew)); return@transformWhile false }
                    emit(step)
                    state.working
                }.distinctUntilChanged().conflate().collect { step ->
                    if (step.phase == Phase.ASKING && step.hidden && !shown) { shown = true; screen.show() }
                    val private = step.phase == Phase.DONE && engine.state.value.replyIsPrivate && actions.isLocked()
                    if ((step.phase == Phase.DONE || step.phase == Phase.ASKING) && step.text.isNotBlank() && !private && settings.current().watchVoice == WatchVoice.PHONE) speaker.say(step.text)
                    net.send(new.node, WatchLine.STATE, step.bytes())
                    // An answer grows word by word, and a watch does not need every word at once.
                    if (step.phase == Phase.THINKING) delay(STEP_MILLIS)
                }
            }
        }
    }

    private suspend fun step(talk: Talk, state: ChatState): ToWatch {
        val question = state.question
        return when {
            question != null -> ToWatch(
                talk.id, Phase.ASKING, if (talk.sure) question.text.inLanguage(talk.language) else "", talk.language == Language.HEBREW, System.identityHashCode(question),
                if (talk.sure) question.options.map { it.inLanguage(talk.language) } else emptyList(), hidden = !talk.sure,
                aloud = talk.sure && settings.current().watchVoice == WatchVoice.WATCH,
            )
            state.working -> ToWatch(talk.id, Phase.THINKING, state.answer.orEmpty(), hebrew, phoneLocked = actions.isLocked())
            // Something private stays on the phone, unless the watch is certainly on the user's wrist.
            state.replyIsPrivate && !talk.sure -> ToWatch(talk.id, Phase.DONE, "", hebrew, hidden = true)
            else -> ToWatch(talk.id, Phase.DONE, state.reply.orEmpty(), (Language.dominant(state.reply.orEmpty()) ?: talk.language) == Language.HEBREW, aloud = settings.current().watchVoice == WatchVoice.WATCH)
        }
    }

    private companion object {
        const val HOLD_MILLIS = 50_000L
        const val FOLLOW_MILLIS = 5 * 60_000L
        const val STEP_MILLIS = 400L
    }
}
