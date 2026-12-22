package app.ultron.assistant.core.profile

import app.ultron.assistant.core.offline.ModelStore
import app.ultron.assistant.core.offline.ModelUse
import app.ultron.assistant.core.wake.SAMPLE_RATE
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Turns a voice into numbers that are similar for the same person. */
interface VoicePrints {
    val ready: Boolean
    /** Null when there is too little speech. */
    suspend fun of(sound: List<ShortArray>): FloatArray?
}

@Singleton
class SherpaVoicePrints @Inject constructor(private val models: ModelStore) : VoicePrints {
    private val lock = Mutex()
    override val ready get() = models.ready(ModelUse.WHO) != null

    override suspend fun of(sound: List<ShortArray>): FloatArray? = withContext(Dispatchers.Default) {
        val speech = onlySpeech(sound) ?: return@withContext null
        val model = models.ready(ModelUse.WHO) ?: return@withContext null
        lock.withLock {
            // Used once in a while, so it does not stay in the memory.
            val extractor = SpeakerEmbeddingExtractor(config = SpeakerEmbeddingExtractorConfig("${models.folder(model)}/speaker.onnx", 2, false, "cpu"))
            try { compute(extractor, speech) } finally { extractor.release() }
        }
    }

    companion object {
        internal fun compute(extractor: SpeakerEmbeddingExtractor, speech: FloatArray): FloatArray {
            val stream = extractor.createStream()
            stream.acceptWaveform(speech, SAMPLE_RATE)
            stream.inputFinished()
            return extractor.compute(stream).also { stream.release() }
        }
    }
}

/** Drops the silence. Less than a second of speech says too little about a voice. */
internal fun onlySpeech(sound: List<ShortArray>): FloatArray? {
    fun loudness(piece: ShortArray) = sqrt(piece.sumOf { it.toDouble() * it } / piece.size.coerceAtLeast(1))
    val pieces = sound.filter { it.isNotEmpty() }
    val most = pieces.maxOfOrNull(::loudness) ?: return null
    val speech = pieces.filter { loudness(it) > most / 12 && loudness(it) > 60 }
    if (speech.sumOf { it.size } < SAMPLE_RATE) return null
    return speech.flatMap { it.asIterable() }.let { all -> FloatArray(all.size) { all[it] / 32_768f } }
}

internal fun similarity(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size) return 0f
    var both = 0f; var x = 0f; var y = 0f
    for (i in a.indices) { both += a[i] * b[i]; x += a[i] * a[i]; y += b[i] * b[i] }
    return if (x == 0f || y == 0f) 0f else both / sqrt(x * y)
}

/** Decides whose voice it is, and switches to the guest when it is not clear. */
@Singleton
class WhoSpeaks @Inject constructor(private val profiles: Profiles, private val prints: VoicePrints) {
    val on get() = profiles.state.value.recognize && !profiles.kids && prints.ready

    suspend fun listenTo(sound: List<ShortArray>) {
        if (!on) return
        val print = prints.of(sound)
        val best = if (print == null) emptyList() else profiles.state.value.people.filter { it.hasVoice }
            .mapNotNull { person -> profiles.voice(person.id)?.let { person to similarity(it, print) } }.sortedByDescending { it.second }
        val sure = best.firstOrNull()?.takeIf { it.second >= ENOUGH && it.second - (best.getOrNull(1)?.second ?: 0f) >= CLEARLY }
        profiles.heard(sure?.first?.id)
    }

    /** The average of a few sentences. */
    suspend fun learn(id: Int, sentences: List<List<ShortArray>>): Boolean {
        val all = sentences.map { prints.of(it) ?: return false }
        profiles.keepVoice(id, FloatArray(all[0].size) { i -> all.map { it[i] }.average().toFloat() })
        return true
    }

    companion object {
        /** From the test in docs/PROFILES.md. A higher number sends the right person to the guest profile more often. */
        const val ENOUGH = 0.63f
        const val CLEARLY = 0.05f
    }
}
