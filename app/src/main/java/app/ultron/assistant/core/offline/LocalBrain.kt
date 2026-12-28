package app.ultron.assistant.core.offline

import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.brain.GeminiBrain
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.ThinkWith
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** A language model in a file. */
interface PhoneModel {
    /** Slow, and takes a lot of memory. */
    fun open(file: File)
    fun close()
    /** [turns] ends with what the user says now. */
    fun answer(instructions: String, turns: List<BrainTurn>): Flow<String>
}

/** Google's LiteRT-LM. It runs on the processor, because the graphics chip fails on some phones. */
class LiteRtModel @Inject constructor(@param:ApplicationContext private val context: Context) : PhoneModel {
    private var engine: Engine? = null

    override fun open(file: File) {
        engine = Engine(EngineConfig(modelPath = file.path, backend = Backend.CPU(), maxNumTokens = MOST_TOKENS, cacheDir = context.cacheDir.path)).also { it.initialize() }
    }

    override fun close() { engine?.close(); engine = null }

    override fun answer(instructions: String, turns: List<BrainTurn>): Flow<String> = flow {
        val history = turns.dropLast(1).map { if (it.fromUser) Message.user(it.text) else Message.model(it.text) }
        val setup = ConversationConfig(systemInstruction = Contents.of(instructions), initialMessages = history, samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.6))
        checkNotNull(engine).createConversation(setup).use { conversation ->
            conversation.sendMessageAsync(turns.last().text, mapOf("enable_thinking" to false)).collect { emit(it.toString()) }
        }
    }

    private companion object { const val MOST_TOKENS = 2_048 }
}

/**
 * Simple chat with a small model on the phone. These models invent facts when they write Hebrew, so a Hebrew question is translated
 * to English on the phone, and the answer is translated back.
 *
 * It gets no actions: commands never depend on it.
 */
@Singleton
class LocalBrain @Inject constructor(private val models: ModelStore, private val model: PhoneModel, private val translator: Translator) : Brain {
    private val lock = Mutex()
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default + app.ultron.assistant.core.ErrorLog.keepRunning("offline"))
    private var open: String? = null
    private var release: Job? = null

    override val ready get() = models.ready(ModelUse.CHAT) != null
    override val cloudReady get() = false
    override suspend fun test(key: String) = Unit
    override suspend fun models() = emptyList<app.ultron.assistant.core.brain.BrainModel>()

    override fun reply(request: BrainRequest, act: suspend (String, Map<String, Any>) -> String): Flow<BrainEvent> = flow {
        val question = request.turns.last().text
        if (needsLiveInfo(question)) throw BrainException(BrainError.LIVE_INFO)
        lock.withLock {
            val chosen = models.ready(ModelUse.CHAT) ?: throw BrainException(BrainError.NO_MODEL)
            release?.cancel()
            try {
                if (open != chosen.id) {
                    close()
                    model.open(File(models.folder(chosen), chosen.files.single().name))
                    open = chosen.id
                }
                emit(BrainEvent.Answering(onPhone = true))
                val hebrew = (request.answerIn ?: Language.dominant(question)) == Language.HEBREW
                val turns = request.turns.takeLast(MOST_TURNS).map { turn ->
                    if (Language.dominant(turn.text) == Language.HEBREW) BrainTurn(turn.fromUser, translate(turn.text, Language.HEBREW, Language.ENGLISH)) else turn
                }
                var said = false
                val thoughts = WithoutThoughts()
                val english = StringBuilder()
                model.answer(if (request.manner.isEmpty()) INSTRUCTIONS else "$INSTRUCTIONS ${request.manner}", turns).collect { piece ->
                    val text = thoughts.add(piece)
                    if (hebrew) english.append(text) else if (text.isNotEmpty()) { said = true; emit(BrainEvent.Text(text)) }
                }
                if (english.isNotBlank()) { said = true; emit(BrainEvent.Text(translate(english.toString().trim(), Language.ENGLISH, Language.HEBREW))) }
                if (!said) throw BrainException(BrainError.EMPTY)
            } catch (problem: BrainException) {
                throw problem
            } catch (stopped: kotlinx.coroutines.CancellationException) {
                throw stopped
            } catch (problem: Exception) {
                close()
                throw BrainException(BrainError.PHONE_MODEL, problem)
            } finally {
                release = scope.launch { delay(KEEP_MILLIS); lock.withLock { close() } }
            }
        }
    }.flowOn(Dispatchers.Default)

    private suspend fun translate(text: String, from: Language, to: Language): String =
        (withTimeoutOrNull(TRANSLATION_MILLIS) { translator.translate(text, from, to) } as? Translated.Text)?.text ?: throw BrainException(BrainError.NO_TRANSLATION)

    private fun close() { if (open != null) model.close(); open = null }

    /** Gives the memory back at once, for example before the file is deleted. */
    suspend fun letGo() = lock.withLock { close() }

    companion object {
        private const val KEEP_MILLIS = 90_000L
        private const val MOST_TURNS = 7

        /** Short on purpose. "Say so if you are not sure" made both models refuse even the capital of France. docs/OFFLINE.md */
        internal const val INSTRUCTIONS = "You are Ultron, a smart and friendly assistant on a phone. Answer in one to three short plain sentences. " +
            "Use your general knowledge. You cannot control the phone."
        private const val TRANSLATION_MILLIS = 40_000L

        private val LIVE = Regex(
            """\b(weather|forecast|temperature outside|rain(?:ing)?|news|headlines|score|who won|stock|bitcoin|exchange rate|price of|how much (?:is|does|costs?)|traffic|flight|latest|current(?:ly)?|right now|this week|today'?s|open now|prime minister|president)\b|""" +
                """מזג.?ה?אוויר|תחזית|גשם|חדשות|כותרות|תוצאה|תוצאות|מי ניצח|מניה|מניות|ביטקוין|שער ה|כמה עולה|מחיר|פקקים|טיסה|עדכני|כרגע|השבוע|פתוח עכשיו|ראש הממשלה|נשיא""",
            RegexOption.IGNORE_CASE,
        )

        /** Questions whose answer changes. A model without internet can only guess, so it is not asked. */
        fun needsLiveInfo(text: String) = LIVE.containsMatchIn(text)
    }
}

/** Some models first write what they think between two marks. That is not part of the answer. */
internal class WithoutThoughts {
    private var waiting = ""
    private var inside = false
    fun add(piece: String): String {
        waiting += piece
        val out = StringBuilder()
        while (true) {
            val mark = if (inside) "</think>" else "<think>"
            val at = waiting.indexOf(mark)
            if (at >= 0) {
                if (!inside) out.append(waiting, 0, at)
                waiting = waiting.substring(at + mark.length)
                inside = !inside
                continue
            }
            // The end may be the start of a mark.
            val keep = (minOf(mark.length - 1, waiting.length) downTo 1).firstOrNull { mark.startsWith(waiting.takeLast(it)) } ?: 0
            if (!inside) out.append(waiting, 0, waiting.length - keep)
            waiting = waiting.takeLast(keep)
            return out.toString()
        }
    }
}

/** The cloud when there is internet and a key, otherwise the phone. */
@Singleton
class SwitchingBrain @Inject constructor(private val cloud: GeminiBrain, private val phone: LocalBrain, private val settings: SettingsStore, private val device: DeviceState) : Brain {
    override fun prepare() { if (device.isOnline()) cloud.prepare() }
    override val ready get() = cloud.ready || phone.ready
    override val cloudReady get() = cloud.ready
    override val phoneReady get() = phone.ready
    override suspend fun test(key: String) = cloud.test(key)
    override suspend fun models() = cloud.models()

    override fun reply(request: BrainRequest, act: suspend (String, Map<String, Any>) -> String): Flow<BrainEvent> = flow {
        if (request.onlyPhone) return@flow phone.reply(request, act).collect { emit(it) }
        val choice = settings.current().thinkWith
        val online = device.isOnline()
        val local = !request.needsCloud && phone.ready && choice != ThinkWith.CLOUD
        if (local && (choice == ThinkWith.PHONE || !online || !cloud.ready)) return@flow phone.reply(request, act).collect { emit(it) }
        if (!cloud.ready) throw BrainException(BrainError.NO_KEY)
        if (!online) throw BrainException(BrainError.OFFLINE)
        var started = false
        emit(BrainEvent.Answering(onPhone = false))
        try {
            cloud.reply(request) { id, arguments -> started = true; act(id, arguments) }.collect { if (it is BrainEvent.Text) started = true; emit(it) }
        } catch (problem: BrainException) {
            // The internet stopped before the answer began.
            if (!local || started || problem.error !in TEMPORARY) throw problem
            phone.reply(request, act).collect { emit(it) }
        }
    }

    private companion object { val TEMPORARY = setOf(BrainError.OFFLINE, BrainError.SERVER, BrainError.LIMIT) }
}
