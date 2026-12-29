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
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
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

/** [word] is the number of the word in [text] that is being said now. */
data class Spoken(val text: String, val word: Int)
private val NothingSpoken: StateFlow<Spoken?> = MutableStateFlow(null)
/** How loud and how fast an answer is. */
enum class Manner(internal val volume: Float, internal val rate: Float) { NORMAL(1f, 1f), SOFT(0.5f, 0.94f), LOUD(1f, 0.96f) }

/** Speaks text aloud, one piece after another. */
interface Speaker {
    val speaking: StateFlow<Boolean>
    val spoken: StateFlow<Spoken?> get() = NothingSpoken
    /** Without the character's voice, for someone who is upset. */
    var calm: Boolean
        get() = false
        set(_) = Unit
    /** Quiet and soft, because the user whispered or it is night. */
    var whisper: Boolean
        get() = false
        set(_) = Unit
    /** Only for the answer that is said again. */
    var slow: Boolean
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
    private val own: OwnVoice,
) : Speaker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ErrorLog.keepRunning("speech"))
    private val mutableSpeaking = MutableStateFlow(false)
    override var calm = false
    @Volatile override var whisper = false
    @Volatile override var slow = false
    override var manner = Manner.NORMAL
    /** The volume before it was raised, and what it was raised to. */
    private var raised: Pair<Int, Int>? = null
    override val speaking: StateFlow<Boolean> = mutableSpeaking

    private val mutableSpoken = MutableStateFlow<Spoken?>(null)
    override val spoken: StateFlow<Spoken?> = mutableSpoken
    /** Follows one sentence. The words are counted, because a name may be said in another spelling than it is written. */
    private inner class Follower(val text: String, parts: List<String>) {
        private val shown = count(text)
        private val said = parts.sumOf(::count).coerceAtLeast(1)
        private var before = 0
        @Volatile var told = false
        fun word(inPart: Int) { mutableSpoken.value = Spoken(text, ((before + inPart) * shown / said).coerceIn(0, (shown - 1).coerceAtLeast(0))) }
        fun over(part: String) { before += count(part) }
    }
    private fun count(text: String) = text.split(' ', '\n').count(String::isNotEmpty)
    @Volatile private var follower: Follower? = null
    @Volatile private var part = ""

    private val waiting = ArrayDeque<String>()
    /** Missing voices that the user already heard about. */
    private val missed = mutableSetOf<String>()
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
        // During a call the other side would hear it. The answer is on the screen.
        if (context.getSystemService(AudioManager::class.java).mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }) return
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
            // The own voice speaks also on a phone without any voice engine.
            val tts = engine() ?: if (own.name.value == null) return else null
            mutableSpeaking.value = true
            audio.requestAudioFocus(focus)
            if (manner == Manner.LOUD) raise(audio)
            while (waiting.isNotEmpty()) {
                val text = waiting.removeFirst()
                val now = app.ultron.assistant.core.persona.PersonaVoices.dress(settings.current())
                val parts = Language.split(if (now.sayNames) app.ultron.assistant.core.names.SaidNames.apply(text, now.saidNames) else text)
                val follow = if (now.subtitles) Follower(text, parts.map { it.second }) else null
                follower = follow
                parts.forEach { (language, one) ->
                    part = one
                    // Not every engine tells which word it says, and a changed voice never does. Until then the time is estimated.
                    val guess = follow?.let { scope.launch { estimate(it, one, now.speechRate) } }
                    try { if (!speakOwn(language ?: Language.ENGLISH, one, now) && tts != null) speak(tts, language ?: Language.ENGLISH, one, now) } finally { guess?.cancel() }
                    follow?.over(one)
                }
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

    private suspend fun estimate(follow: Follower, text: String, rate: Float) {
        // The voice begins when there is sound, and not when it is asked to speak.
        val began = VoiceLevel.begun
        var left = 3_000; while ((VoiceLevel.begun == 0L || VoiceLevel.begun == began) && left > 0) { delay(50); left -= 50 }
        text.split(' ', '\n').filter(String::isNotEmpty).forEachIndexed { i, word ->
            if (follow.told) return
            follow.word(i)
            delay(((word.length + 1) * LETTER_USUAL / rate.coerceAtLeast(0.3f)).toLong())
        }
    }

    private fun quiet() { follower = null; mutableSpoken.value = null; mutableSpeaking.value = false; VoiceLevel.prepare() }

    /** False when the own voice is not chosen, or could not speak. Then the phone's voice does. */
    private suspend fun speakOwn(language: Language, text: String, settings: UltronSettings): Boolean {
        if (language != Language.ENGLISH || settings.englishVoice != OwnVoice.ID || own.name.value == null) return false
        val character = if (calm) Personality.SERIOUS else settings.personality
        val pieces = Pieces()
        val rate = settings.speechRate * character.rate * (if (whisper) 0.92f else manner.rate) * if (slow) 0.65f else 1f
        val pitch = (character.pitch * settings.voicePitch * (if (settings.voiceDeep) DEEP else 1f) * if (whisper) 0.94f else 1f).coerceIn(0.4f, 2f)
        val whole = own.follows
        VoiceLevel.prepare()
        return coroutineScope {
            val job = coroutineContext[Job]
            val made = async {
                try {
                    if (whole) own.say(text, 1f, { pieces.rate = it }) { sound -> pieces.add(sound); job?.isActive != false }
                    else phrases(text, settings).all { one ->
                        own.say(one.text, rate * one.rate, { pieces.rate = it }) { sound -> pieces.add(sound, one.gain); job?.isActive != false }.also { if (it) pieces.rest(one.pause) }
                    }
                } finally { pieces.sound.close() }
            }
            val played = play(pieces, settings.robotic, settings.voiceEcho, human(settings), pitch, if (whole) rate.coerceIn(0.5f, 2f) else 1f)
            made.await() && played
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

    private suspend fun speak(tts: TextToSpeech, language: Language, text: String, settings: UltronSettings) {
        var chosen = settings.voice(language)?.let { name -> tts.allVoices().find { it.name == name } }
        settings.voice(language)?.let { name -> if (chosen == null && settings.personaVoices && name != OwnVoice.ID && missed.add(name)) waiting += app.ultron.assistant.core.action.LocalizedText("הקול של האישיות הזו לא נמצא בטלפון, אז אני מדבר בקול הרגיל.", "The voice of this personality is not on the phone, so I speak with the usual one.").inLanguage(language) }
        var ready = if (chosen != null) tts.setVoice(chosen) == TextToSpeech.SUCCESS else tts.setLanguage(language.locale) >= 0
        // A voice from the internet stays silent without it, so one that is on the phone speaks instead.
        if ((chosen ?: tts.usedVoice())?.isNetworkConnectionRequired == true && !device.isOnline()) {
            chosen = tts.allVoices().filter { Language.of(it.locale.language) == language && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }.maxByOrNull { it.quality }
            ready = chosen != null && tts.setVoice(chosen) == TextToSpeech.SUCCESS
        }
        // Without a voice for this language, silence is better than unreadable noise.
        if (!ready) return
        val character = if (calm) Personality.SERIOUS else settings.personality
        val rate = settings.speechRate * character.rate * (if (whisper) 0.92f else manner.rate) * if (slow) 0.65f else 1f
        val pitch = character.pitch * settings.voicePitch * (if (settings.voiceDeep) DEEP else 1f) * if (whisper) 0.94f else 1f
        val said = phrases(text, settings)
        fun dress(one: Phrase) { tts.setSpeechRate((rate * one.rate).coerceAtLeast(0.2f)); tts.setPitch((pitch * one.pitch).coerceIn(0.4f, 2f)) }
        val human = human(settings)
        VoiceLevel.prepare()
        if (settings.robotic || settings.voiceEcho || human > 0) if (speakChanged(tts, said, settings.robotic, settings.voiceEcho, human, ::dress)) return
        said.forEach { one ->
            dress(one)
            utter(tts, one.text.length) { id -> tts.speak(one.text, TextToSpeech.QUEUE_ADD, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (whisper) QUIET else manner.volume) }, id) }
            if (one.pause > 0) utter(tts, 0) { id -> tts.playSilentUtterance(one.pause.toLong(), TextToSpeech.QUEUE_ADD, id) }
        }
    }

    /** The parts of a sentence with their feeling. Without that, and when it is said again slowly, the sentence is one plain part. */
    private fun phrases(text: String, settings: UltronSettings): List<Phrase> = if (!settings.expressive || slow) listOf(Phrase(text)) else Expression.phrases(text, if (calm || whisper) Tone.CALM else null)

    /** How much of the machine is heard. Less of it for someone who is upset or whispers. */
    private fun human(settings: UltronSettings) = if (!settings.humanRobot) 0f else settings.robotAmount.coerceIn(0f, 1f) * if (calm || whisper) 0.5f else 1f

    /** The pieces of one sentence, on their way from the voice engine to the loudspeaker. */
    private class Pieces {
        @Volatile var rate = 0
        @Volatile var gain = 1f
        @Volatile var count = 0
        val sound = Channel<ShortArray>(Channel.UNLIMITED)
        fun add(piece: ShortArray, louder: Float = gain) {
            count++
            sound.trySend(if (louder == 1f) piece else ShortArray(piece.size) { (piece[it] * louder).toInt().coerceIn(-32_768, 32_767).toShort() })
        }
        fun rest(millis: Int) { if (millis > 0 && rate > 0) sound.trySend(ShortArray(rate * millis / 1_000)) }
    }
    private val changing = ConcurrentHashMap<String, Pieces>()

    /** False when the engine gave no sound that can be changed. Then the plain voice speaks. */
    private suspend fun speakChanged(tts: TextToSpeech, said: List<Phrase>, robotic: Boolean, echo: Boolean, human: Float, dress: (Phrase) -> Unit): Boolean {
        val file = File(context.cacheDir, "speech-${UUID.randomUUID()}.wav")
        val pieces = Pieces()
        try {
            return coroutineScope {
                // The voice is made faster than it is heard, so the next part is ready before the one before it ends.
                val made = async {
                    try {
                        for (one in said) {
                            val id = UUID.randomUUID().toString()
                            val before = pieces.count
                            changing[id] = pieces
                            pieces.gain = one.gain
                            dress(one)
                            val works = try { utter(tts, one.text.length, id) { tts.synthesizeToFile(one.text, Bundle(), file, it) } } finally { changing -= id }
                            if (!works) break
                            // An engine that did not send pieces still wrote the file.
                            if (pieces.count == before) withContext(Dispatchers.IO) { runCatching { readWav(file.readBytes()) }.getOrNull() }?.let { pieces.rate = it.sampleRate; pieces.add(it.samples) }
                            pieces.rest(one.pause)
                        }
                    } finally { pieces.sound.close() }
                }
                play(pieces, robotic, echo, human).also { made.await() }
            }
        } finally {
            file.delete()
        }
    }

    private suspend fun play(pieces: Pieces, robotic: Boolean, echo: Boolean, human: Float, pitch: Float = 1f, speed: Float = 1f): Boolean = withContext(Dispatchers.Default) {
        var track: AudioTrack? = null
        var effect: VoiceEffect? = null
        var written = 0
        suspend fun write(sound: ShortArray) {
            val out = track ?: return
            var from = 0
            while (from < sound.size) {
                val count = out.write(sound, from, sound.size - from, AudioTrack.WRITE_NON_BLOCKING)
                if (count < 0) return
                from += count
                written += count
                if (count == 0) delay(10)
            }
        }
        try {
            for (piece in pieces.sound) {
                if (pieces.rate == 0) continue
                if (track == null) {
                    val format = AudioFormat.Builder().setSampleRate(pieces.rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    val least = AudioTrack.getMinBufferSize(pieces.rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2_048)
                    track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(least * 2).build()
                    effect = VoiceEffect(pieces.rate, robotic, echo, human)
                    track.setVolume(if (whisper) QUIET else manner.volume)
                    if (pitch != 1f || speed != 1f) runCatching { track.playbackParams = android.media.PlaybackParams().setPitch(pitch).setSpeed(speed) }
                    track.play()
                    VoiceLevel.begin()
                }
                val changed = checkNotNull(effect).change(piece)
                VoiceLevel.add(changed, pieces.rate)
                write(changed)
            }
            val playing = track ?: return@withContext false
            effect?.end()?.let { write(it) }
            playing.stop() // Plays what is still waiting, and then ends.
            var left = (written * 1_000L / pieces.rate.coerceAtLeast(1) / speed).toLong() + 500
            while (playing.playbackHeadPosition < written && left > 0) { delay(20); left -= 20; if (playing.playState == AudioTrack.PLAYSTATE_STOPPED && playing.playbackHeadPosition == 0) break }
            true
        } finally {
            track?.release()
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
            .let { all -> if (language == Language.ENGLISH && own.name.value != null) listOf(VoiceOption(OwnVoice.ID, null, needsInternet = false, installed = true)) + all else all }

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
            override fun onBeginSynthesis(id: String, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) { rate = if (audioFormat == AudioFormat.ENCODING_PCM_16BIT && channelCount == 1) sampleRateInHz else 0; changing[id]?.rate = rate }
            override fun onAudioAvailable(id: String, audio: ByteArray) {
                if (rate <= 0) return
                val sound = ShortArray(audio.size / 2) { i -> ((audio[i * 2 + 1].toInt() shl 8) or (audio[i * 2].toInt() and 0xFF)).toShort() }
                changing[id]?.add(sound) ?: VoiceLevel.add(sound, rate)
            }
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
                // For a changed voice this comes while the sound is made, and not when it is heard.
                if (changing.containsKey(id)) return
                val follow = follower ?: return
                follow.told = true
                follow.word(count(part.take(start)))
            }
            override fun onStart(id: String) { if (!changing.containsKey(id)) VoiceLevel.begin() }
            override fun onDone(id: String) { finished[id]?.complete(true) }
            override fun onStop(id: String, interrupted: Boolean) { finished[id]?.complete(false) }
            @Deprecated("Required by Android")
            override fun onError(id: String) { finished[id]?.complete(false) }
            override fun onError(id: String, code: Int) { finished[id]?.complete(false) }
        })
    }

    private companion object {
        const val DEEP = 0.78f
        const val QUIET = 0.35f
        const val LETTER_USUAL = 72f
        const val START_MILLIS = 12_000L
        /** Slow speech is about 8 letters in a second. */
        const val LETTER_MILLIS = 250L
    }
}
