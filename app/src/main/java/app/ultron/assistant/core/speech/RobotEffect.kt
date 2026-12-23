package app.ultron.assistant.core.speech

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Sound from a WAV file: 16-bit samples, one channel. */
class Sound(val sampleRate: Int, val samples: ShortArray)

/** Reads the simple 16-bit WAV files that speech engines write. Null if it is anything else. */
internal fun readWav(bytes: ByteArray): Sound? {
    if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
    val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var position = 12
    var sampleRate = 0
    while (position + 8 <= bytes.size) {
        val name = String(bytes, position, 4)
        // Some engines leave the size of the last block empty.
        val size = data.getInt(position + 4).takeIf { it >= 0 } ?: Int.MAX_VALUE
        val start = position + 8
        when (name) {
            "fmt " -> {
                val isPlain = data.getShort(start).toInt() == 1 && data.getShort(start + 14).toInt() == 16
                if (!isPlain || data.getShort(start + 2).toInt() != 1) return null
                sampleRate = data.getInt(start + 4)
            }
            "data" -> {
                val length = minOf(size, bytes.size - start) / 2
                return Sound(sampleRate, ShortArray(length) { data.getShort(start + it * 2) }).takeIf { sampleRate > 0 }
            }
        }
        position = start + minOf(size, bytes.size - start) + (size and 1)
    }
    return null
}

/**
 * Changes the voice while it is still being made, piece by piece, so that an effect does not hold up the answer.
 * [human]: from 0 to 1, a light layer of metal that leaves every word clear. It is strong only where a vowel is held, and hardly touches consonants, which carry the words.
 * [robotic]: the sound is shaken 55 times a second and mixed with a very short echo. [echo]: it comes back softer, as in a hall.
 */
internal class VoiceEffect(private val rate: Int, private val robotic: Boolean, private val echo: Boolean, private val human: Float = 0f) {
    private val metal = FloatArray((rate * 9 / 1_000).coerceAtLeast(1))
    private val hall = FloatArray((rate * 170 / 1_000).coerceAtLeast(1))
    private var at = 0L
    // Two very short pipes of different length, so that no single note stands out.
    private val pipe = FloatArray((rate * 33 / 10_000).coerceAtLeast(1))
    private val tube = FloatArray((rate * 51 / 10_000).coerceAtLeast(1))
    private var low = 0f
    private var deep = 0f
    private var all = 0f
    /** Grows while a vowel lasts. */
    private var held = 0f
    private val follow = 1f / (rate * 0.012f)

    private fun metal(now: Float): Float {
        low += 0.22f * (now - low)
        deep += follow * (kotlin.math.abs(low) - deep)
        all += follow * (kotlin.math.abs(now) - all)
        held = if (all > 500 && deep > all * 0.55f) (held + 1f / (rate * 0.14f)).coerceAtMost(1f) else (held - 1f / (rate * 0.03f)).coerceAtLeast(0f)
        val a = (at % pipe.size).toInt(); val b = (at % tube.size).toInt()
        val first = now + pipe[a] * 0.5f; val second = now - tube[b] * 0.42f
        pipe[a] = first; tube[b] = second
        val shaken = now * sin(2 * PI * 62 * at / rate).toFloat()
        val edge = kotlin.math.tanh(now / 5_000f) * 5_000f - low
        return now * (1 - 0.42f * human) + human * (0.3f * (first + second) * (0.55f + 0.45f * held) + held * (0.5f * shaken + 0.22f * edge))
    }

    fun change(piece: ShortArray) = ShortArray(piece.size) { i ->
        var now = piece[i].toFloat()
        if (human > 0) now = metal(now)
        if (robotic) {
            val slot = (at % metal.size).toInt()
            now = now * (0.55f + 0.45f * sin(2 * PI * 55 * at / rate).toFloat()) + metal[slot] * 0.45f
            metal[slot] = now
        }
        if (echo) {
            val slot = (at % hall.size).toInt()
            now += hall[slot] * 0.38f
            hall[slot] = now
        }
        at++
        soft(now)
    }

    /** What still sounds after the last word. */
    fun end(): ShortArray = if (echo) change(ShortArray(rate * 6 / 10)) else ShortArray(0)

    /** Loud parts are pressed together instead of being cut off, which would crackle. */
    private fun soft(value: Float): Short {
        val size = kotlin.math.abs(value) / Short.MAX_VALUE
        if (size <= KNEE) return value.toInt().toShort()
        val pressed = KNEE + (1 - KNEE) * kotlin.math.tanh((size - KNEE) / (1 - KNEE))
        return (pressed * Short.MAX_VALUE * if (value < 0) -1 else 1).toInt().toShort()
    }

    private companion object { const val KNEE = 0.7f }
}
