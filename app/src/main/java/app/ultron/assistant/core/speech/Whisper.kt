package app.ultron.assistant.core.speech

import kotlin.math.sqrt

/**
 * Whether the user whispered. A whisper has no pitch. Only the last sentence is looked at, in memory, and only a yes or no is kept.
 * Measured in tools/whisper/measure.py: of 240 normal recordings none was taken for a whisper. 2% of 172 whispers made by a computer were missed.
 */
object Whisper {
    private const val FRAME = 320
    private const val MOST = 16_000 * 8
    private val lock = Any()
    private var sound = ShortArray(MOST)
    private var size = 0

    fun begin() = synchronized(lock) { size = 0 }
    fun heard(piece: ShortArray) = synchronized(lock) {
        // The first eight seconds are more than enough.
        val count = minOf(piece.size, MOST - size)
        if (count > 0) { piece.copyInto(sound, size, 0, count); size += count }
    }

    /** Asks once, after the sentence. The sound is forgotten. */
    fun end(): Boolean {
        val all = synchronized(lock) { sound.copyOf(size).also { sound.fill(0, 0, size); size = 0 } }
        return whispered(all)
    }

    internal fun whispered(all: ShortArray): Boolean {
        val loud = (0 until all.size / FRAME).map { i -> var sum = 0.0; for (at in i * FRAME until (i + 1) * FRAME) sum += all[at].toDouble() * all[at]; sqrt(sum / FRAME) }
        if (loud.isEmpty()) return false
        val floor = loud.sorted()[loud.size / 10]
        val spoken = loud.indices.filter { loud[it] > maxOf(2.2 * floor, 60.0) }
        // Less than a third of a second is a click or a cough.
        if (spoken.size < 15) return false
        return spoken.count { Voicing.of(all, FRAME, it * FRAME) > Voicing.PITCH } < 0.2 * spoken.size
    }
}
