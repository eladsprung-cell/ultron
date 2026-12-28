package app.ultron.assistant.ui.core

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ultron's mind: linked points on a ball that turns in space around the ember. A voice pushes them outward, thinking
 * fires the links, speaking sends waves over them, and an error lets them drift apart.
 * Everything is worked out once and written into the same arrays, so that drawing makes no garbage.
 */
internal object MindSphere {
    const val POINTS = 72
    private const val NEAREST = 3
    private val x = FloatArray(POINTS)
    private val y = FloatArray(POINTS)
    private val z = FloatArray(POINTS)
    /** Pairs of points, one after the other. Each link is there once. */
    val links: IntArray

    init {
        // Even places on a ball: the golden angle.
        val step = PI * (3 - sqrt(5.0))
        repeat(POINTS) { i ->
            val high = 1 - 2 * (i + 0.5) / POINTS
            val wide = sqrt(1 - high * high)
            x[i] = (cos(step * i) * wide).toFloat(); y[i] = high.toFloat(); z[i] = (sin(step * i) * wide).toFloat()
        }
        links = (0 until POINTS).flatMap { a ->
            (0 until POINTS).filter { it != a }.sortedBy { b -> (x[a] - x[b]).let { it * it } + (y[a] - y[b]).let { it * it } + (z[a] - z[b]).let { it * it } }.take(NEAREST).map { b -> minOf(a, b) to maxOf(a, b) }
        }.distinct().flatMap { listOf(it.first, it.second) }.toIntArray()
    }

    private val screenX = FloatArray(POINTS)
    private val screenY = FloatArray(POINTS)
    private val near = FloatArray(POINTS)

    fun draw(scope: DrawScope, radius: Float, bright: Color, metal: Color, light: Float, motion: Motion) = with(scope) {
        val spin = motion.spin * 2 * PI.toFloat()
        val cosSpin = cos(spin); val sinSpin = sin(spin)
        val lean = 0.42f + 0.12f * sin(motion.beat * 2 * PI.toFloat())
        val cosLean = cos(lean); val sinLean = sin(lean)
        val ball = radius * (0.49f + 0.05f * motion.level + 0.02f * motion.pulse)
        repeat(POINTS) { i ->
            val turnedX = x[i] * cosSpin + z[i] * sinSpin
            val turnedZ = z[i] * cosSpin - x[i] * sinSpin
            val high = y[i] * cosLean - turnedZ * sinLean
            val deep = y[i] * sinLean + turnedZ * cosLean
            // A wave runs from the top to the bottom while he speaks.
            val wave = motion.speak * (0.04f + 0.10f * motion.level) * sin((y[i] * 5 - motion.beat * 60 * PI.toFloat()))
            val apart = motion.broken * (0.10f + 0.28f * ((i * 37) % 23) / 23f)
            val size = ball * (1 + wave + apart)
            screenX[i] = center.x + turnedX * size
            screenY[i] = center.y + high * size + motion.broken * radius * 0.05f * ((i * 13) % 7) / 7f
            near[i] = (deep + 1) / 2
        }
        for (k in links.indices step 2) {
            val a = links[k]; val b = links[k + 1]
            val depth = (near[a] + near[b]) / 2
            // Each link has its own moment. While thinking, many of them light up one after the other.
            val fire = motion.think * (1 - abs(((k * 0.137f + motion.beat * 16).mod(1f)) - 0.5f) * 7).coerceIn(0f, 1f)
            val alpha = ((0.05f + 0.22f * depth) * (1 - 0.85f * motion.broken) + 0.8f * fire * (0.35f + 0.65f * depth)) * light
            drawLine(if (fire > 0.05f) bright else metal, Offset(screenX[a], screenY[a]), Offset(screenX[b], screenY[b]), radius * (0.005f + 0.010f * fire), alpha = alpha.coerceIn(0f, 1f))
        }
        repeat(POINTS) { i ->
            val alpha = (0.18f + 0.82f * near[i] * near[i]) * light
            drawCircle(if (i % 4 == 0) metal else bright, radius * (0.007f + 0.013f * near[i] + 0.008f * motion.level), Offset(screenX[i], screenY[i]), alpha = alpha)
        }
    }
}
