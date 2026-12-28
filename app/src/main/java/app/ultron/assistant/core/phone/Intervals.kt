package app.ultron.assistant.core.phone

import kotlin.math.PI
import kotlin.math.sin

/** A training: [work] seconds, then [rest] seconds, [rounds] times. All of it is one long sound, so that no part of it can drift. */
data class Intervals(val work: Int, val rest: Int, val rounds: Int) {
    /** There is no rest after the last round. */
    val seconds get() = LEAD + rounds * work + (rounds - 1) * rest

    /** What is heard in every second, from the first one to the end. */
    fun sounds(): Sequence<Sound> = sequence {
        repeat(LEAD) { yield(if (LEAD - it <= TICKS) Sound.TICK else Sound.SILENCE) }
        for (round in 1..rounds) {
            yieldAll(part(work, Sound.WORK))
            if (round < rounds) yieldAll(part(rest, Sound.REST))
        }
        yield(Sound.END)
    }

    /** The last three seconds of a part tick, when it is long enough for that. */
    private fun part(length: Int, first: Sound) = (0 until length).asSequence().map { if (it == 0) first else if (length > TICKS + 1 && length - it <= TICKS) Sound.TICK else Sound.SILENCE }

    enum class Sound(private val hertz: Int, private val length: Double) {
        SILENCE(0, 0.0), TICK(900, 0.08), WORK(1_500, 0.6), REST(600, 0.6), END(1_500, 0.95);

        /** Exactly one second. */
        fun samples(rate: Int): ShortArray = ShortArray(rate) { i ->
            val at = i.toDouble() / rate
            // It fades in and out, or the loudspeaker would crack.
            if (at >= length) 0 else (sin(2 * PI * hertz * at) * minOf(1.0, at / 0.01, (length - at) / 0.01) * 24_000).toInt().toShort()
        }
    }

    companion object {
        /** The answer is spoken before the first round. */
        const val LEAD = 10
        private const val TICKS = 3
        const val MOST = 3_600
    }
}
