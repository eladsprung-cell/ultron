package app.ultron.assistant.core.speech

import android.os.SystemClock
import kotlin.math.log10
import kotlin.math.sqrt

/** How loud the user and Ultron are right now, from 0 to 1, for the glowing core. Only this number is kept, never the sound. */
object VoiceLevel {
    @Volatile private var user = 0f
    @Volatile private var userAt = 0L
    private var low = 0f
    private var high = 1f

    /** Android does not say in which range a recognizer reports, so the range is learned while listening. */
    fun heard(decibels: Float) {
        if (decibels.isNaN()) return
        if (userAt == 0L) { low = decibels; high = decibels + 6 }
        low = minOf(low, decibels); high = maxOf(high, decibels)
        set((decibels - low) / (high - low))
    }

    fun heard(piece: ShortArray) = set(loudness(piece, 0, piece.size))

    private fun set(level: Float) { user = level.coerceIn(0f, 1f); userAt = SystemClock.uptimeMillis() }
    fun quiet() { user = 0f; userAt = 0L }
    fun user(now: Long = SystemClock.uptimeMillis()) = if (now - userAt < 400) user else 0f

    // Ultron's voice is ready before it is heard, so the loudness is kept in steps and read by the clock.
    private val steps = java.util.Collections.synchronizedList(ArrayList<Float>())
    @Volatile private var startedAt = 0L
    fun prepare() { startedAt = 0L; steps.clear() }
    fun add(samples: ShortArray, rate: Int) {
        val size = (rate * STEP / 1_000).toInt().coerceAtLeast(1)
        for (from in samples.indices step size) steps += loudness(samples, from, minOf(from + size, samples.size))
    }
    /** When the voice was first heard, or 0 while it is only being prepared. */
    val begun get() = startedAt
    fun begin() { startedAt = SystemClock.uptimeMillis() }
    fun ultron(now: Long = SystemClock.uptimeMillis()) = if (startedAt == 0L) 0f else synchronized(steps) { steps.getOrElse(((now - startedAt) / STEP).toInt()) { 0f } }

    const val STEP = 40L
    private fun loudness(samples: ShortArray, from: Int, to: Int): Float {
        if (to <= from) return 0f
        var sum = 0.0
        for (i in from until to) sum += samples[i].toDouble() * samples[i]
        // From a whisper of -45 decibels to a loud -12.
        return ((20 * log10(sqrt(sum / (to - from)).coerceAtLeast(1.0) / 32_768) + 45) / 33).toFloat().coerceIn(0f, 1f)
    }
}
