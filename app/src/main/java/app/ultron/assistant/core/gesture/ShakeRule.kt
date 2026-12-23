package app.ultron.assistant.core.gesture

import kotlin.math.sqrt

/**
 * A firm double shake: three quick turns of a strong push, out of a hand that was calm just before. Running is never calm, and that
 * tells them apart. The same rule is in tools/gestures/measure.py. Measured there on real recordings of a phone in a trouser pocket:
 * none in 6 hours of walking and 3 hours of stairs, 18 in 4.8 hours of jogging.
 */
class ShakeRule {
    private var gravity: FloatArray? = null
    private var time = 0.0
    private var push: FloatArray? = null
    private var pushed = -9.0
    private val turns = ArrayDeque<Double>()
    private var restUntil = -9.0
    private var moved = -9.0
    private var began = -9.0

    /** [now] in seconds. True once for each double shake. */
    fun add(now: Double, x: Float, y: Float, z: Float): Boolean {
        var down = gravity
        if (down == null || now - time > 1) {
            down = floatArrayOf(x, y, z); push = null; turns.clear()
            // Nothing is known about what came before.
            moved = now; began = now - LONGEST
        }
        val step = (now - time).coerceIn(0.0, 0.2)
        time = now
        val part = (step / (0.5 + step)).toFloat()
        down[0] += (x - down[0]) * part; down[1] += (y - down[1]) * part; down[2] += (z - down[2]) * part
        gravity = down
        val here = floatArrayOf(x - down[0], y - down[1], z - down[2])
        val size = size(here)
        if (size > CALM) { if (now - moved > STILL) began = now; moved = now }
        if (size < FORCE || now < restUntil) return false
        val before = push
        if (before != null && now - pushed <= TURN && here[0] * before[0] + here[1] * before[1] + here[2] * before[2] < -0.6f * size * size(before)) {
            turns.removeAll { now - it > WINDOW }; turns += now
        } else if (before == null || now - pushed > TURN) turns.clear()
        push = here; pushed = now
        if (turns.size < TURNS) return false
        turns.clear(); push = null
        return (now - began <= LONGEST).also { if (it) restUntil = now + 2 }
    }

    private fun size(a: FloatArray) = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])

    private companion object { const val FORCE = 14f; const val CALM = 6f; const val TURNS = 3; const val TURN = 0.3; const val WINDOW = 1.1; const val STILL = 0.5; const val LONGEST = 1.4 }
}

/** The phone was not lying on its face, was turned over, and stayed there for a moment. */
class FlipRule {
    private var up = false
    private var since = Double.NaN

    fun add(now: Double, x: Float, y: Float, z: Float): Boolean {
        if (z > -4f) { up = true; since = Double.NaN; return false }
        // On its face and still: all of the gravity is on the back of the screen.
        if (z > -8.8f || z < -11f || x * x + y * y > 9f) { since = Double.NaN; return false }
        if (since.isNaN()) since = now
        if (!up || now - since < 0.35) return false
        up = false
        return true
    }
}
