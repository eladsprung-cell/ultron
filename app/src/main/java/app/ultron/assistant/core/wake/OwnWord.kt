package app.ultron.assistant.core.wake

import android.content.Context
import android.util.Base64
import android.util.Half
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.random.asJavaRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Tells how much the last two seconds sound like one phrase, 0 to 1. */
interface WakeScorer : AutoCloseable {
    val info: WakePhrase
    fun score(embeddings: FloatArray): Float
    override fun close() = Unit
}

/** Other sounds, as numbers: 40,000 moments of speech (FLEURS, CC BY 4.0) and 20,000 of doors, water, music and so on (FSD50K, only CC0), and how they are spread. Made by wakeword/own_words.py. */
internal class OtherSpeech(bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun floats(count: Int) = FloatArray(count) { data.float }
    val small = data.int
    private val directions = data.int
    private val steps = data.int
    private val moments = data.int
    private val scale = data.float
    private val firm = data.float
    private val rest = data.float
    private val middle = floats(EMBEDDING)
    private val spread = floats(EMBEDDING)
    private val turn = floats(small * EMBEDDING)
    val length = steps * small
    val average = floats(length)
    private val strength = floats(directions)
    @android.annotation.SuppressLint("HalfFloat") // The file really holds half floats.
    private val basis = FloatArray(directions * length) { Half.toFloat(data.short) }
    private val speech = ByteArray(moments * small).also(data::get)

    /** The 16 embeddings of two seconds, each made shorter, one after the other. */
    fun reduce(embeddings: FloatArray): FloatArray {
        val out = FloatArray(length); val one = FloatArray(EMBEDDING)
        for (step in 0 until steps) {
            var sum = 0f
            for (i in 0 until EMBEDDING) { one[i] = (embeddings[step * EMBEDDING + i] - middle[i]) / spread[i]; sum += one[i] * one[i] }
            val size = sqrt(sum) + 1e-6f
            for (row in 0 until small) { var value = 0f; for (i in 0 until EMBEDDING) value += turn[row * EMBEDDING + i] * one[i]; out[step * small + row] = value / size }
        }
        return out
    }

    /** What tells the phrase from other speech. */
    fun direction(phrase: FloatArray): FloatArray {
        val far = FloatArray(length) { phrase[it] - average[it] }
        val out = FloatArray(length) { far[it] / rest }
        for (d in 0 until directions) {
            var part = 0f
            for (i in 0 until length) part += basis[d * length + i] * far[i]
            val change = part / (strength[d] + firm) - part / rest
            for (i in 0 until length) out[i] += basis[d * length + i] * change
        }
        val size = sqrt(out.fold(0f) { all, it -> all + it * it }) + 1e-9f
        for (i in out.indices) out[i] /= size
        return out
    }

    /** The highest score that other speech gets, two moments in a row. */
    fun highest(direction: FloatArray): Float {
        var best = -Float.MAX_VALUE; var before = -Float.MAX_VALUE
        for (start in 0..moments - steps) {
            var sum = 0f; val from = start * small
            for (i in 0 until length) sum += speech[from + i] * direction[i]
            best = max(best, min(before, sum)); before = sum
        }
        return best / scale
    }
}

internal class OwnWordModel(override val info: WakePhrase, private val other: OtherSpeech, private val direction: FloatArray, private val low: Float, private val high: Float) : WakeScorer {
    /** Fits the limits of [WakeDecision]: in the middle of the sensitivity, a fifth of the way from other speech to the user's own. */
    override fun score(embeddings: FloatArray): Float = (2 * (dot(other.reduce(embeddings), direction) - low) / (high - low) + 0.25f).coerceIn(0f, 1f)
}

private fun dot(a: FloatArray, b: FloatArray): Float { var sum = 0f; for (i in a.indices) sum += a[i] * b[i]; return sum }

enum class Learned { DONE, /** No clear word, or a word that is too short or too long. */ UNCLEAR, /** It sounds too much like other speech. */ TOO_COMMON }

/** A phrase that the person who uses the phone recorded. The recordings themselves are never kept: only the numbers that were learned. */
@Singleton
class OwnWord @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val phrases: WakePhrases) {
    private fun other() = OtherSpeech(context.assets.open("wake/own_words.bin").use { it.readBytes() })

    /** The word in one recording, without the silence around it. Null when there is none that fits. */
    fun cut(recording: ShortArray): ShortArray? {
        val piece = SAMPLE_RATE / 50
        val loud = (0 until recording.size / piece).map { i -> var sum = 0.0; for (j in 0 until piece) sum += recording[i * piece + j].toDouble().pow(2); sqrt(sum / piece) }
        if (loud.size < 20) return null
        val floor = loud.sorted()[loud.size / 5]; val top = loud.max()
        if (top < 200 || top < floor * 4) return null
        val limit = max(floor * 2.5, top * 0.08)
        val first = loud.indexOfFirst { it > limit }; val last = loud.indexOfLast { it > limit }
        val millis = (last - first + 1) * 20
        // At the very edge, a part of the word is missing.
        if (millis !in 450..1_700 || last == loud.lastIndex || first == 0) return null
        return recording.copyOfRange(first * piece, (last + 1) * piece)
    }

    suspend fun learn(name: String, words: List<ShortArray>): Learned = withContext(Dispatchers.Default) {
        val other = other(); val random = Random(7)
        val heard = phrases.features().use { features -> words.map { word -> hear(features, other, word, noisy = false, random) to hear(features, other, word, noisy = true, random) } }
        if (heard.any { (clean, noisy) -> clean.at.isEmpty() || noisy.at.isEmpty() }) return@withContext Learned.UNCLEAR
        class Rule(val direction: FloatArray, val low: Float, val high: Float)
        fun rule(from: List<Pair<Heard, Heard>>): Rule {
            val all = from.flatMap { it.first.at + it.second.at }
            val direction = other.direction(FloatArray(other.length) { i -> all.sumOf { it[i].toDouble() }.toFloat() / all.size })
            return Rule(direction, other.highest(direction), from.map { it.first.peak(direction) }.sorted().let { (it[it.size / 2] + it[(it.size - 1) / 2]) / 2 })
        }
        // Each recording is checked by what the others taught.
        val good = heard.indices.count { i -> rule(heard.filterIndexed { j, _ -> j != i }).let { it.high > it.low && heard[i].first.peak(it.direction) >= it.low + 0.2f * (it.high - it.low) } }
        val final = rule(heard)
        if (good < heard.size - 1 || final.high - final.low < 0.02f) return@withContext Learned.TOO_COMMON
        val numbers = ByteBuffer.allocate(4 * (final.direction.size + 2)).order(ByteOrder.LITTLE_ENDIAN).apply { putFloat(final.low); putFloat(final.high); final.direction.forEach(::putFloat) }
        settings.update { it.copy(ownWake = JSONObject().put("name", name.trim().take(40)).put("data", Base64.encodeToString(numbers.array(), Base64.NO_WRAP)).toString()) }
        Learned.DONE
    }

    suspend fun forget() = settings.update { it.copy(ownWake = "") }

    /** Null when nothing was recorded, or when a backup holds something else. */
    fun model(saved: String): WakeScorer? {
        val name = name(saved) ?: return null
        return try {
            val other = other()
            val numbers = ByteBuffer.wrap(Base64.decode(JSONObject(saved).getString("data"), Base64.NO_WRAP)).order(ByteOrder.LITTLE_ENDIAN)
            if (numbers.remaining() != 4 * (other.length + 2)) return null
            val low = numbers.float; val high = numbers.float; val direction = FloatArray(other.length) { numbers.float }
            if (!(high > low) || direction.any { !it.isFinite() }) null else OwnWordModel(WakePhrase(ID, name, false), other, direction, low, high)
        } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }
    }

    private class Heard(/** The moments right after the word. */ val at: List<FloatArray>, private val all: List<FloatArray>) {
        fun peak(direction: FloatArray) = all.map { dot(it, direction) }.zipWithNext(::min).maxOrNull() ?: -Float.MAX_VALUE
    }

    /** The word after two quiet seconds, exactly as the training script does it. */
    private fun hear(features: WakeFeatures, other: OtherSpeech, word: ShortArray, noisy: Boolean, random: Random): Heard {
        val before = (SAMPLE_RATE * 2.2).toInt() + random.nextInt(CHUNK)
        val sound = FloatArray(before + word.size + SAMPLE_RATE / 2)
        for (i in word.indices) sound[before + i] = word[i].toFloat()
        if (noisy) {
            // An invented room: some fading echoes.
            val dry = sound.copyOf()
            repeat(24) { val late = random.nextInt(200, SAMPLE_RATE * 35 / 100); val part = 0.35f * (1 - late / (SAMPLE_RATE * 0.36f)) * random.nextFloat() * if (random.nextBoolean()) 1 else -1; for (i in late until sound.size) sound[i] += dry[i - late] * part }
        }
        val power = sqrt(word.sumOf { it.toDouble() * it } / word.size)
        val level = (power * 10.0.pow(-(if (noisy) random.nextDouble(5.0, 12.0) else random.nextDouble(22.0, 35.0)) / 20)).toFloat()
        // Between a hiss and a hum.
        val dull = random.nextFloat() * 0.9f; val keep = sqrt(1 - dull * dull); var last = 0f; val gauss = random.asJavaRandom()
        for (i in sound.indices) { last = dull * last + keep * gauss.nextGaussian().toFloat(); sound[i] += level * last }
        features.reset()
        val chunks = sound.size / CHUNK; val chunk = ShortArray(CHUNK)
        val at = mutableListOf<FloatArray>(); val all = mutableListOf<FloatArray>()
        for (c in 0 until chunks) {
            for (i in 0 until CHUNK) chunk[i] = sound[c * CHUNK + i].toInt().coerceIn(-32_768, 32_767).toShort()
            val small = features.add(chunk)?.let(other::reduce) ?: continue
            all += small
            if (c in chunks - 7..chunks - 3) at += small
        }
        return Heard(at, all)
    }

    companion object {
        const val ID = "own"
        const val RECORDINGS = 6
        fun name(saved: String): String? = if (saved.isBlank()) null else try { JSONObject(saved).getString("name").ifBlank { null } } catch (_: JSONException) { null }
    }
}
