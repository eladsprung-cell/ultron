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

/** A metallic voice: the sound is shaken 55 times a second and mixed with a very short echo. */
internal fun robotic(sound: Sound): Sound {
    val delay = sound.sampleRate * 9 / 1_000
    val output = FloatArray(sound.samples.size)
    for (i in sound.samples.indices) {
        val shake = 0.55f + 0.45f * sin(2 * PI * 55 * i / sound.sampleRate).toFloat()
        val echo = if (i >= delay) output[i - delay] * 0.45f else 0f
        output[i] = sound.samples[i] * shake + echo
    }
    val peak = output.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
    val scale = if (peak > Short.MAX_VALUE) Short.MAX_VALUE / peak else 1f
    return Sound(sound.sampleRate, ShortArray(output.size) { (output[it] * scale).toInt().toShort() })
}
