package app.ultron.assistant.core.speech

import kotlin.math.sqrt

/** How much a short piece of sound repeats itself like a voice with a pitch, from 0 to 1. Noise and a whisper stay low. */
object Voicing {
    private const val RATE = 16_000
    /** Above this it is a voice. Chosen with tools/whisper/measure.py. */
    const val PITCH = 0.7
    fun of(sound: ShortArray, count: Int = sound.size, from: Int = 0): Double {
        val low = RATE / 350; val high = minOf(RATE / 80, count / 2)
        if (high <= low) return 0.0
        var best = 0.0
        val mean = (0 until count).sumOf { sound[from + it].toDouble() } / count
        for (lag in low..high) {
            var product = 0.0; var first = 0.0; var second = 0.0
            for (i in 0 until count - lag) {
                val a = sound[from + i] - mean; val b = sound[from + i + lag] - mean
                product += a * b; first += a * a; second += b * b
            }
            if (first > 0 && second > 0) best = maxOf(best, product / sqrt(first * second))
        }
        return best
    }
}
