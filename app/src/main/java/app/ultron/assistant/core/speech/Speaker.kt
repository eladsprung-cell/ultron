package app.ultron.assistant.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class VoiceGender { MALE, FEMALE }

data class VoiceOption(val name: String, val gender: VoiceGender?, val needsInternet: Boolean, val installed: Boolean)

enum class VoiceStatus { READY, NEEDS_DOWNLOAD, NOT_SUPPORTED, NO_ENGINE }

/** How loud and how fast an answer is. */
enum class Manner(internal val volume: Float, internal val rate: Float) { NORMAL(1f, 1f), SOFT(0.5f, 0.94f), LOUD(1f, 0.96f) }

/** Speaks text aloud, one piece after another. */
interface Speaker {
    val speaking: StateFlow<Boolean>
    /** Without the character's voice, for someone who is upset. */
    var calm: Boolean
        get() = false
        set(_) = Unit
    var manner: Manner
        get() = Manner.NORMAL
        set(_) = Unit
    fun say(text: String)
    fun stop()
    suspend fun voices(language: Language): List<VoiceOption>
    suspend fun status(language: Language): VoiceStatus
}

suspend fun Speaker.awaitQuiet() { speaking.first { !it } }

/**
 * Android voices have no gender field. Some engines put the word in the name or features, so only
 * those are shown as male or female.
 */
internal fun genderOf(name: String, features: Set<String>): VoiceGender? {
    val words = (features + name).flatMap { it.lowercase().split(Regex("[^a-z]+")) }.toSet()
    return when {
        "female" in words -> VoiceGender.FEMALE
        "male" in words -> VoiceGender.MALE
        else -> null
    }
}

@Singleton
class AndroidSpeaker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val device: app.ultron.assistant.core.action.DeviceState,
) : Speaker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ErrorLog.keepRunning("speech"))
    private val mutableSpeaking = MutableStateFlow(false)
    override var calm = false
    override var manner = Manner.NORMAL
    /** Sentences that are only made now and heard later. */
    private val making: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** The volume before it was raised, and what it was raised to. */
    private var raised: Pair<Int, Int>? = null
    override val speaking: StateFlow<Boolean> = mutableSpeaking

    private val waiting = ArrayDeque<String>()
    private var worker: Job? = null
    private val finished = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private var engine: CompletableDeferred<TextToSpeech?>? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    override fun say(text: String) {
        if (text.none(Char::isLetterOrDigit)) return
        scope.launch {
            waiting += text
            if (worker?.isActive != true) worker = scope.launch { work() }
        }
    }

    override fun stop() {
        waiting.clear()
        worker?.cancel()
        worker = null
        scope.launch { engineIfReady()?.stop() }
        quiet()
    }

    private suspend fun work() {
        val audio = context.getSystemService(AudioManager::class.java)
        try {
            val tts = engine() ?: return
            mutableSpeaking.value = true
            audio.requestAudioFocus(focus)
            if (manner == Manner.LOUD) raise(audio)
            while (waiting.isNotEmpty()) {
                val text = waiting.removeFirst()
                val now = settings.current()
                Language.split(text).forEach { (language, part) -> speak(tts, language ?: Language.ENGLISH, part, now) }
            }
        } finally {
            // After stop() a new worker may already be speaking. An old, cancelled one must not end its sentence for it.
            val me = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            if (worker == null || worker === me) {
                audio.abandonAudioFocusRequest(focus)
                lower(audio)
                quiet()
            }
        }
    }

    /** Three steps louder while he speaks in noise, but never close to the loudest. */
    private fun raise(audio: AudioManager) {
        if (raised != null) return
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val wanted = (now + 3).coerceAtMost(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 85 / 100)
        // Do Not Disturb may forbid it. Then he speaks as usual.
        if (now > 0 && wanted > now && runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0) }.isSuccess) raised = now to wanted
    }

    /** Not when the user changed the volume in the meantime. */
    private fun lower(audio: AudioManager) {
        val (before, wanted) = raised ?: return
        raised = null
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == wanted) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0) }
    }

    private fun quiet() { mutableSpeaking.value = false; VoiceLevel.prepare() }

    private suspend fun speak(tts: TextToSpeech, language: Language, text: String, settings: UltronSettings) {
        var chosen = settings.voice(language)?.let { name -> tts.allVoices().find { it.name == name } }
        var ready = if (chosen != null) tts.setVoice(chosen) == TextToSpeech.SUCCESS else tts.setLanguage(language.locale) >= 0
        // A voice from the internet stays silent without it, so one that is on the phone speaks instead.
        if ((chosen ?: tts.usedVoice())?.isNetworkConnectionRequired == true && !device.isOnline()) {
            chosen = tts.allVoices().filter { Language.of(it.locale.language) == language && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }.maxByOrNull { it.quality }
            ready = chosen != null && tts.setVoice(chosen) == TextToSpeech.SUCCESS
        }
        // Without a voice for this language, silence is better than unreadable noise.
        if (!ready) return
        val character = if (calm) Personality.SERIOUS else settings.personality
        tts.setSpeechRate(settings.speechRate * character.rate * manner.rate)
        tts.setPitch(character.pitch)
        VoiceLevel.prepare()
        if (!settings.robotic || !speakRobotic(tts, text)) {
            utter(tts, text.length) { id -> tts.speak(text, TextToSpeech.QUEUE_ADD, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, manner.volume) }, id) }
        }
    }

    /** Sentence by sentence, so that he starts after the first one and not after the whole answer. The next one is made while this one plays. */
    private suspend fun speakRobotic(tts: TextToSpeech, text: String): Boolean = coroutineScope {
        val pieces = SentenceSplitter().let { all -> all.add(text) + listOfNotNull(all.finish()) }
        if (pieces.isEmpty()) return@coroutineScope false
        var next: Deferred<Sound?> = async { roboticSound(tts, pieces.first()) }
        pieces.indices.forEach { i ->
            val sound = next.await()
            if (sound == null) {
                if (i == 0) return@coroutineScope false
                // Better the rest in the usual voice than half an answer.
                utter(tts, text.length) { id -> tts.speak(pieces.drop(i).joinToString(" "), TextToSpeech.QUEUE_ADD, Bundle(), id) }
                return@coroutineScope true
            }
            if (i < pieces.lastIndex) next = async { roboticSound(tts, pieces[i + 1]) }
            play(sound)
        }
        true
    }

    private suspend fun roboticSound(tts: TextToSpeech, text: String): Sound? {
        val file = File(context.cacheDir, "speech-${UUID.randomUUID()}.wav")
        val id = UUID.randomUUID().toString()
        making += id
        try {
            if (!utter(tts, text.length, id) { tts.synthesizeToFile(text, Bundle(), file, it) }) return null
            return withContext(Dispatchers.Default) { readWav(file.readBytes())?.let(::robotic) }
        } finally {
            making -= id
            file.delete()
        }
    }

    private suspend fun play(sound: Sound) {
        if (sound.samples.isEmpty()) return
        val format = AudioFormat.Builder()
            .setSampleRate(sound.sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(sound.samples.size * 2)
            .build()
        try {
            track.write(sound.samples, 0, sound.samples.size)
            VoiceLevel.prepare()
            VoiceLevel.add(sound.samples, sound.sampleRate)
            track.setVolume(manner.volume)
            track.play()
            VoiceLevel.begin()
            val longest = sound.samples.size * 1_000L / sound.sampleRate + 500
            var waited = 0L
            while (track.playbackHeadPosition < sound.samples.size && waited < longest) {
                delay(20)
                waited += 20
            }
        } finally {
            track.release()
        }
    }

    private fun TextToSpeech.usedVoice(): Voice? = runCatching { voice }.getOrNull()

    /** Runs one speech request and waits for its end. An engine that never answers must not leave Ultron "speaking" for ever. */
    private suspend fun utter(tts: TextToSpeech, letters: Int, id: String = UUID.randomUUID().toString(), request: (String) -> Int): Boolean {
        val end = CompletableDeferred<Boolean>()
        finished[id] = end
        try {
            if (request(id) != TextToSpeech.SUCCESS) return false
            return withTimeoutOrNull(START_MILLIS + letters * LETTER_MILLIS) { end.await() } ?: false.also {
                ErrorLog.note("speech: the voice did not answer")
                tts.stop()
            }
        } finally {
            finished -= id
        }
    }

    override suspend fun voices(language: Language): List<VoiceOption> =
        engine()?.allVoices().orEmpty()
            .filter { Language.of(it.locale.language) == language }
            .map {
                VoiceOption(
                    name = it.name,
                    gender = genderOf(it.name, it.features.orEmpty()),
                    needsInternet = it.isNetworkConnectionRequired,
                    installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty(),
                )
            }
            .sortedWith(compareBy({ !it.installed }, { it.needsInternet }, { it.name }))

    override suspend fun status(language: Language): VoiceStatus {
        val tts = engine() ?: return VoiceStatus.NO_ENGINE
        return when (tts.isLanguageAvailable(language.locale)) {
            TextToSpeech.LANG_MISSING_DATA -> VoiceStatus.NEEDS_DOWNLOAD
            TextToSpeech.LANG_NOT_SUPPORTED -> VoiceStatus.NOT_SUPPORTED
            else -> VoiceStatus.READY
        }
    }

    private fun TextToSpeech.allVoices(): Set<Voice> = runCatching { voices }.getOrNull().orEmpty()

    private suspend fun engine(): TextToSpeech? = withContext(Dispatchers.Main.immediate) {
        val existing = engine
        // After a failure, try again: the user may have installed an engine since.
        if (existing != null && !(existing.isCompleted && existing.await() == null)) return@withContext existing.await()
        val started = CompletableDeferred<TextToSpeech?>()
        engine = started
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context) { status ->
            // A failed engine is shut down, or every retry would leave one more bound to the TTS service.
            if (status != TextToSpeech.SUCCESS) tts?.shutdown()
            scope.launch { started.complete(tts.takeIf { status == TextToSpeech.SUCCESS }?.also(::prepare)) }
        }
        started.await()
    }

    private suspend fun engineIfReady() = engine?.takeIf { it.isCompleted }?.await()

    private fun prepare(tts: TextToSpeech) {
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private var rate = 0
            override fun onBeginSynthesis(id: String, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) { rate = if (audioFormat == AudioFormat.ENCODING_PCM_16BIT && channelCount == 1) sampleRateInHz else 0 }
            override fun onAudioAvailable(id: String, audio: ByteArray) {
                if (rate > 0 && id !in making) VoiceLevel.add(ShortArray(audio.size / 2) { i -> ((audio[i * 2 + 1].toInt() shl 8) or (audio[i * 2].toInt() and 0xFF)).toShort() }, rate)
            }
            override fun onStart(id: String) { if (id !in making) VoiceLevel.begin() }
            override fun onDone(id: String) { finished[id]?.complete(true) }
            override fun onStop(id: String, interrupted: Boolean) { finished[id]?.complete(false) }
            @Deprecated("Required by Android")
            override fun onError(id: String) { finished[id]?.complete(false) }
            override fun onError(id: String, code: Int) { finished[id]?.complete(false) }
        })
    }

    private companion object {
        const val START_MILLIS = 12_000L
        /** Slow speech is about 8 letters in a second. */
        const val LETTER_MILLIS = 250L
    }
}
