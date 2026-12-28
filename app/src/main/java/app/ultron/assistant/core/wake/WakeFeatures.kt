package app.ultron.assistant.core.wake

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

const val SAMPLE_RATE = 16_000
/** 80 milliseconds. Each one gives one embedding: 96 numbers that describe the sound. */
const val CHUNK = 1_280
private const val OVERLAP = 480
private const val BANDS = 32
internal const val EMBEDDING = 96
private const val LINES_PER_CHUNK = 8
private const val LINES = 76
/** How many embeddings a wake word model looks at: about two seconds. */
const val STEPS = 16

internal fun session(model: ByteArray): OrtSession {
    val options = OrtSession.SessionOptions().apply {
        // One slow, steady thread uses less battery than several fast ones.
        setIntraOpNumThreads(1)
        setInterOpNumThreads(1)
    }
    return OrtEnvironment.getEnvironment().createSession(model, options)
}

internal fun OrtSession.run(input: FloatArray, vararg shape: Long): FloatArray =
    OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(input), shape).use { tensor ->
        run(mapOf(inputNames.first() to tensor)).use { result ->
            val buffer = (result[0] as OnnxTensor).floatBuffer
            FloatArray(buffer.remaining()).also(buffer::get)
        }
    }

/**
 * Turns sound into the numbers that wake word models understand. wakeword/wakeword.py does exactly the
 * same during training, and WakeTest compares the two.
 *
 * The second network costs most of the work, so it waits while it is quiet and catches up on the last
 * two seconds as soon as there is a sound. The result is the same as when it never waits.
 */
class WakeFeatures(mel: ByteArray, embedding: ByteArray) : AutoCloseable {
    private val melSession = session(mel)
    private val embeddingSession = session(embedding)

    private val samples = FloatArray(OVERLAP + CHUNK)
    private val lines = FloatArray((LINES + (STEPS - 1) * LINES_PER_CHUNK) * BANDS)
    private val embeddings = FloatArray(STEPS * EMBEDDING)
    /** The newest embeddings that were not calculated yet. */
    private var missing = STEPS
    private var quietFor = 0
    private var floor = 0f

    init { reset() }

    /** How loud the room is when nobody speaks. */
    val roomLevel get() = floor

    /** In steady noise a voice may be no louder than the room, so waiting for something louder would miss it. Costs battery. */
    var neverWait = false

    /** Forgets everything heard so far. */
    fun reset() {
        samples.fill(0f)
        lines.fill(1f)
        missing = STEPS
        quietFor = 0
        floor = 0f
    }

    /** Returns the last two seconds as [STEPS] embeddings, or null while there is nothing to hear. */
    fun add(chunk: ShortArray): FloatArray? {
        require(chunk.size == CHUNK)
        samples.copyInto(samples, 0, CHUNK)
        for (i in chunk.indices) samples[OVERLAP + i] = chunk[i].toFloat()
        val new = melSession.run(samples, 1, samples.size.toLong())
        lines.copyInto(lines, 0, new.size)
        for (i in new.indices) lines[lines.size - new.size + i] = new[i] / 10 + 2
        missing = min(missing + 1, STEPS)
        // Always asked, because it also learns how loud the room is.
        if (isQuiet(chunk) && !neverWait) return null

        embeddings.copyInto(embeddings, 0, missing * EMBEDDING)
        val batch = FloatArray(missing * LINES * BANDS)
        for (i in 0 until missing) {
            val end = lines.size - (missing - 1 - i) * LINES_PER_CHUNK * BANDS
            lines.copyInto(batch, i * LINES * BANDS, end - LINES * BANDS, end)
        }
        embeddingSession.run(batch, missing.toLong(), LINES.toLong(), BANDS.toLong(), 1)
            .copyInto(embeddings, (STEPS - missing) * EMBEDDING)
        missing = 0
        return embeddings
    }

    /** Learns how loud the room is when nobody speaks. A phrase two seconds after a sound still counts. */
    private fun isQuiet(chunk: ShortArray): Boolean {
        var sum = 0.0
        for (sample in chunk) sum += sample.toDouble() * sample
        val loudness = sqrt(sum / chunk.size).toFloat()
        floor = if (floor == 0f) loudness else if (loudness < floor) floor * 0.7f + loudness * 0.3f else floor * 1.01f
        quietFor = if (loudness > max(floor * 1.5f, 12f)) 0 else quietFor + 1
        return quietFor > STEPS / 2
    }

    override fun close() {
        melSession.close()
        embeddingSession.close()
    }
}

/** One phrase that Ultron can wake up to. */
class WakeModel(override val info: WakePhrase, model: ByteArray) : WakeScorer {
    private val session = session(model)
    override fun score(embeddings: FloatArray): Float = session.run(embeddings, 1, STEPS.toLong(), EMBEDDING.toLong())[0]
    override fun close() = session.close()

    companion object {
        /** The name inside a model file, or null when it is not a wake word model that fits. */
        fun check(bytes: ByteArray, fileName: String): String? = try {
            session(bytes).use { session ->
                val fits = session.inputNames.size == 1 &&
                    session.run(FloatArray(STEPS * EMBEDDING), 1, STEPS.toLong(), EMBEDDING.toLong()).let { it.size == 1 && it[0] in 0f..1f }
                val saved = session.metadata.customMetadata["name"]
                if (fits) (saved ?: fileName.substringBeforeLast('.').replace('_', ' ')).take(40).trim().ifEmpty { "?" } else null
            }
        } catch (_: Exception) { // A file of another kind can fail in many ways.
            null
        }
    }
}

/** Decides when a score is a real wake. Two high scores in a row are needed, so one odd noise is not enough. */
class WakeDecision(private val threshold: Float) {
    private var before = 0f
    private var rest = 0

    fun add(score: Float): Boolean {
        if (rest > 0) {
            rest--
            before = 0f
            return false
        }
        val woke = score >= threshold && before >= threshold
        before = score
        if (woke) rest = REST
        return woke
    }

    companion object {
        /** Two seconds. */
        const val REST = 25
        /** [sensitivity] is 0 to 1. Higher wakes more easily, and also more often by mistake. */
        fun threshold(sensitivity: Float, stricter: Float = 0f) = (0.95f - 0.6f * sensitivity.coerceIn(0f, 1f) + stricter).coerceAtMost(0.97f)
    }
}
