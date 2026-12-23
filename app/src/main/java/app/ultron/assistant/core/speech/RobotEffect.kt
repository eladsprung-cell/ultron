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
 * [robotic]: the sound is shaken 55 times a second and mixed with a very short echo. [echo]: it comes back softer, as in a hall.
 */
internal class VoiceEffect(private val rate: Int, private val robotic: Boolean, private val echo: Boolean) {
    private val metal = FloatArray((rate * 9 / 1_000).coerceAtLeast(1))
    private val hall = FloatArray((rate * 170 / 1_000).coerceAtLeast(1))
    private var at = 0L

    fun change(piece: ShortArray) = ShortArray(piece.size) { i ->
        var now = piece[i].toFloat()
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
