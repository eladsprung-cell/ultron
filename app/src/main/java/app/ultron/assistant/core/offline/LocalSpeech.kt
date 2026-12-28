package app.ultron.assistant.core.offline

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.settings.HearWith
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.speech.BothLanguages
import app.ultron.assistant.core.speech.VoiceLevel
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.isStopWord
import app.ultron.assistant.core.wake.SAMPLE_RATE
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Sound of 16 kHz in, text out. */
interface Hearing {
    fun add(sound: FloatArray)
    val text: String
    /** Hears out what is still inside and returns the whole text. Afterwards it starts from the beginning. */
    fun finish(): String
}

interface HearingEngine {
    /** Loads the model when needed, and lets go of it some time after the last use. Null when it is not downloaded. */
    suspend fun <T> use(language: Language, block: suspend (Hearing) -> T): T?
    fun has(language: Language): Boolean
}

/** The microphone as a stream of short pieces. */
interface Microphone { fun sound(): Flow<ShortArray> }

class AndroidMicrophone @Inject constructor(@param:ApplicationContext private val context: Context) : Microphone {
    @SuppressLint("MissingPermission")
    override fun sound(): Flow<ShortArray> = flow {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) throw SecurityException()
        val smallest = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(smallest, SAMPLE_RATE * 2))
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED)
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val piece = ShortArray(PIECE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = recorder.read(piece, 0, PIECE)
                check(count > 0)
                emit(piece.copyOf(count))
            }
        } finally {
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)

    private companion object { const val PIECE = 1_600 }
}

@Singleton
class SherpaHearing @Inject constructor(private val models: ModelStore) : HearingEngine {
    private val lock = Mutex()
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default + app.ultron.assistant.core.ErrorLog.keepRunning("offline"))
    private var loaded: Pair<String, Ear>? = null
    private var release: Job? = null

    private fun model(language: Language) = models.ready(if (language == Language.HEBREW) ModelUse.HEAR_HEBREW else ModelUse.HEAR_ENGLISH)
    override fun has(language: Language) = model(language) != null

    override suspend fun <T> use(language: Language, block: suspend (Hearing) -> T): T? = lock.withLock {
        val model = model(language) ?: return null
        release?.cancel()
        if (loaded?.first != model.id) {
            loaded?.second?.release()
            loaded = null
            loaded = model.id to ear(models.folder(model), language)
        }
        val hearing = loaded!!.second.start()
        try {
            block(hearing)
        } finally {
            hearing.close()
            release = scope.launch {
                delay(KEEP_MILLIS)
                lock.withLock { loaded?.second?.release(); loaded = null }
            }
        }
    }

    /** A loaded model. */
    internal interface Ear {
        fun start(): OpenHearing
        fun release()
    }

    internal interface OpenHearing : Hearing { fun close() }

    private class Streaming(private val recognizer: OnlineRecognizer) : Ear {
        override fun start() = SherpaStream(recognizer)
        override fun release() = recognizer.release()
    }

    private class Whole(private val recognizer: OfflineRecognizer) : Ear {
        override fun start() = WholeHearing { sound ->
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(sound, SAMPLE_RATE)
                recognizer.decode(stream)
                recognizer.getResult(stream).text
            } finally {
                stream.release()
            }
        }
        override fun release() = recognizer.release()
    }

    private class SherpaStream(private val recognizer: OnlineRecognizer) : OpenHearing {
        private var stream: OnlineStream = recognizer.createStream()
        override fun add(sound: FloatArray) { stream.acceptWaveform(sound, SAMPLE_RATE); decode() }
        private fun decode() { while (recognizer.isReady(stream)) recognizer.decode(stream) }
        override val text get() = recognizer.getResult(stream).text.trim()
        override fun finish(): String {
            // The model looks ahead, so the last word comes out only after some silence.
            stream.acceptWaveform(FloatArray(SAMPLE_RATE * 5 / 2), SAMPLE_RATE)
            stream.inputFinished()
            decode()
            val all = text
            stream.release()
            stream = recognizer.createStream()
            return all
        }
        override fun close() = stream.release()
    }

    companion object {
        private const val KEEP_MILLIS = 60_000L

        /** The folder tells which kind of model is in it. */
        internal fun ear(folder: File, language: Language): Ear =
            if (File(folder, "model.int8.onnx").exists()) Whole(OfflineRecognizer(config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(nemo = OfflineNemoEncDecCtcModelConfig("$folder/model.int8.onnx"), tokens = "$folder/tokens.txt", numThreads = 2),
            )))
            else Streaming(OnlineRecognizer(config = config(folder, language)))

        private fun config(folder: File, language: Language) = OnlineRecognizerConfig(
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig("$folder/encoder.int8.onnx", "$folder/decoder.int8.onnx", "$folder/joiner.int8.onnx"),
                tokens = "$folder/tokens.txt", numThreads = 2, modelType = if (language == Language.HEBREW) "zipformer2" else "",
            ),
            enableEndpoint = false,
        )
    }
}

/**
 * For a model that hears only whole recordings: it hears everything again while the user talks.
 * The longer the recording, the rarer that is, so the phone does not fall behind.
 */
internal class WholeHearing(private val hear: (FloatArray) -> String) : SherpaHearing.OpenHearing {
    private var sound = FloatArray(SAMPLE_RATE * 4)
    private var size = 0
    private var heardTo = 0
    private var before = ""
    private var now = ""

    override fun add(sound: FloatArray) {
        if (size + sound.size > this.sound.size) this.sound = this.sound.copyOf((size + sound.size) * 2)
        sound.copyInto(this.sound, size)
        size += sound.size
        if (size - heardTo >= maxOf(STEP, size / 12)) look()
        if (size > LONG) cut()
    }

    private fun look() { heardTo = size; now = hear(sound.copyOf(size)).trim() }

    /** Keeps the text of the first part, up to the quietest moment near its end, so no word is cut. */
    private fun cut() {
        val window = SAMPLE_RATE / 10
        val at = (size - 5 * SAMPLE_RATE..size - window step window).minBy { from -> (from until from + window).sumOf { (sound[it] * sound[it]).toDouble() } } + window / 2
        before = join(before, hear(sound.copyOf(at)).trim())
        sound.copyInto(sound, 0, at, size)
        size -= at
        look()
    }

    private fun join(a: String, b: String) = listOf(a, b).filter { it.isNotEmpty() }.joinToString(" ")
    override val text get() = join(before, now)

    override fun finish(): String {
        if (size >= SHORTEST) { add(FloatArray(SAMPLE_RATE / 2)); look() }
        val all = text
        size = 0; heardTo = 0; before = ""; now = ""
        return all
    }

    override fun close() { sound = FloatArray(0); size = 0 }

    private companion object {
        const val STEP = SAMPLE_RATE * 2 / 5
        const val LONG = SAMPLE_RATE * 20
        const val SHORTEST = SAMPLE_RATE / 10
    }
}

/** Ultron's own recognizer. Everything stays on the phone, and it works in airplane mode. */
@Singleton
class LocalSpeech @Inject constructor(private val engine: HearingEngine, private val microphone: Microphone) : SpeechToText {
    fun language(options: ListenOptions) = when (options.language) {
        SpeechLanguage.HEBREW -> Language.HEBREW
        SpeechLanguage.ENGLISH -> Language.ENGLISH
        SpeechLanguage.AUTO -> options.fallback
    }

    fun has(options: ListenOptions) = engine.has(language(options))

    override fun listen(options: ListenOptions): Flow<SpeechEvent> = flow {
        val done = Any()
        try {
            val result = engine.use(language(options)) { hearing ->
                emit(SpeechEvent.Ready)
                val listening = Listening(hearing, options)
                try {
                    (options.feed?.sound() ?: microphone.sound()).collect { piece ->
                        listening.add(piece).forEach { event ->
                            emit(event)
                            if (event is SpeechEvent.Partial) listening.complete = options.enough?.invoke(event.text) != null
                        }
                        if (listening.over) throw Over()
                    }
                    listening.end().forEach { emit(it) }
                } catch (_: Over) {
                    // The user stopped talking.
                }
                done
            }
            if (result == null) emit(SpeechEvent.Failed(SpeechError.NOT_AVAILABLE))
        } catch (_: SecurityException) {
            emit(SpeechEvent.Failed(SpeechError.NO_PERMISSION))
        } catch (stopped: kotlinx.coroutines.CancellationException) {
            throw stopped
        } catch (_: IllegalStateException) {
            // Another app holds the microphone.
            emit(SpeechEvent.Failed(SpeechError.BUSY))
        } finally {
            VoiceLevel.quiet()
            options.feed?.close()
        }
    }.flowOn(Dispatchers.Default)

    private class Over : kotlinx.coroutines.CancellationException("The user stopped talking")
}

/** Decides when a sentence is over. It counts the sound itself and not the clock. */
internal class Listening(private val hearing: Hearing, private val options: ListenOptions) {
    private var heard = ""
    private var quiet = 0L
    var over = false
        private set
    /** What was heard is a whole command, so only new words that are late have to be waited for. */
    var complete = false

    fun add(piece: ShortArray): List<SpeechEvent> {
        VoiceLevel.heard(piece)
        if (options.feed == null) app.ultron.assistant.core.speech.Whisper.heard(piece)
        hearing.add(FloatArray(piece.size) { piece[it] / 32_768f })
        quiet += piece.size
        val text = hearing.text
        if (text != heard) {
            heard = text
            quiet = 0
            complete = false
            return if (text.isBlank()) emptyList() else listOf(SpeechEvent.Partial(text))
        }
        val seconds = quiet.toFloat() / SAMPLE_RATE
        return when {
            heard.isBlank() -> if (seconds > (options.waitSeconds?.toFloat() ?: NOBODY) + options.silenceSeconds) end() else emptyList()
            options.continuous -> if (seconds > PAUSE + LATE) listOf(SpeechEvent.Final(hearing.finish().ifBlank { heard })).also { heard = ""; quiet = 0 } else emptyList()
            seconds > if (complete) LATE else maxOf(options.silenceSeconds.toFloat(), LATE) -> end()
            else -> emptyList()
        }
    }

    fun end(): List<SpeechEvent> {
        over = true
        val text = if (heard.isBlank() && quiet > SAMPLE_RATE * (options.waitSeconds?.toFloat() ?: NOBODY)) "" else hearing.finish().ifBlank { heard }
        return listOf(
            when {
                text.isBlank() -> SpeechEvent.Failed(SpeechError.NOTHING_HEARD)
                !options.continuous && isStopWord(text) -> SpeechEvent.Cancelled
                else -> SpeechEvent.Final(text)
            },
        )
    }

    private companion object {
        /** The models hear in steps of about 1.3 seconds, so new words can be this late. */
        const val LATE = 1.5f
        const val PAUSE = 0.9f
        const val NOBODY = 6f
    }
}

/** Chooses between the phone's recognizer and Ultron's own. */
@Singleton
class SwitchingSpeech @Inject constructor(@param:Named("phone") private val android: SpeechToText, private val local: LocalSpeech, private val settings: SettingsStore, private val device: DeviceState, private val both: BothLanguages, private val phone: PhoneHearing, private val call: app.ultron.assistant.core.calls.CallPhone? = null) : SpeechToText {
    override fun listen(options: ListenOptions): Flow<SpeechEvent> = flow {
        // During a call Android gives the sound only to Ultron himself, because of his accessibility service. Another app would hear silence.
        val own = if (options.language == SpeechLanguage.AUTO) both.first(options.fallback) else local.language(options)
        if (call?.active() == true && local.has(options.only(own))) return@flow emitAll(local.listen(options.only(own)))
        if (device.isOnline()) return@flow emitAll(if (options.language == SpeechLanguage.AUTO) both.listen(options) { one(it, null) } else one(options, null))
        // Without internet only an installed language can be heard. Asking for another one would only fail.
        val first = if (options.language == SpeechLanguage.AUTO) both.first(options.fallback) else local.language(options)
        val wanted = if (options.language == SpeechLanguage.AUTO) listOf(first) + (Language.entries - first) else listOf(first)
        val asked = if (settings.current().hearWith != HearWith.ANDROID && wanted.all { local.has(options.only(it)) }) null else phone.languages()
        // A phone that does not tell may still be able to.
        val able = wanted.filter { local.has(options.only(it)) || asked == null || it in asked.installed }
        when (able.size) {
            0 -> { options.feed?.close(); emit(SpeechEvent.Failed(SpeechError.OFFLINE, wanted)) }
            1 -> emitAll(one(options.only(able.single()), Offline(asked)))
            else -> emitAll(both.listen(options) { one(it, Offline(asked)) })
        }
    }

    private class Offline(val phone: PhoneLanguages?)

    private fun ListenOptions.only(language: Language) = copy(language = if (language == Language.HEBREW) SpeechLanguage.HEBREW else SpeechLanguage.ENGLISH)

    /** Listens in one language. [offline] is null when there is internet. */
    private fun one(options: ListenOptions, offline: Offline?): Flow<SpeechEvent> = flow {
        val language = local.language(options)
        val own = local.has(options)
        val choice = settings.current().hearWith
        val ear = if (offline == null) null else offline.phone?.installed?.get(language)
        val ownFirst = choice == HearWith.ULTRON || offline != null && (choice == HearWith.AUTO || ear == null)
        if (own && ownFirst) return@flow emitAll(local.listen(options))
        var failed: SpeechEvent.Failed? = null
        android.listen(if (offline == null) options else options.copy(offline = ear ?: OfflineEar.USUAL)).collect { event ->
            // Without internet some recognizers only say that something failed.
            val cannot = event is SpeechEvent.Failed && (event.error in CANNOT || offline != null && event.error == SpeechError.FAILED)
            if (cannot) failed = event as SpeechEvent.Failed else emit(event)
        }
        val problem = failed ?: return@flow
        when {
            // The user may have to say it again, but it works.
            own -> emitAll(local.listen(options.copy(feed = null)))
            offline != null || problem.error == SpeechError.OFFLINE -> emit(SpeechEvent.Failed(SpeechError.OFFLINE, listOf(language)))
            else -> emit(problem)
        }
    }

    private companion object { val CANNOT = setOf(SpeechError.OFFLINE, SpeechError.NOT_AVAILABLE, SpeechError.LANGUAGE_MISSING) }
}
