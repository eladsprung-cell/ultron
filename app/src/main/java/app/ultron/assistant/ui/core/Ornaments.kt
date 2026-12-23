package app.ultron.assistant.ui.core

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.Festive
import app.ultron.assistant.core.looks.Holiday
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun way(angle: Double) = Offset(cos(angle).toFloat(), sin(angle).toFloat())
private fun DrawScope.at(radius: Float, turn: Double) = center + way(turn * 2 * PI - PI / 2) * radius

/** The rings of a designed theme. [broken] is the error, which is recognized without its color. */
internal fun DrawScope.shape(shape: CoreShape, radius: Float, color: Color, angle: Float, broken: Boolean) = rotate(angle) {
    val ring = radius * 0.64f; val box = Size(ring * 2, ring * 2); val corner = center - Offset(ring, ring)
    fun arc(start: Float, sweep: Float, width: Float) = drawArc(color, start, sweep, false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
    when (shape) {
        CoreShape.ARCS -> repeat(3) { arc(it * 120f - 90, if (broken) 42f else 98f, radius * 0.055f) }
        CoreShape.RING -> if (broken) repeat(2) { arc(it * 180f - 70, 100f, radius * 0.05f) } else { drawCircle(color, ring, style = Stroke(radius * 0.05f)); drawCircle(color, radius * 0.045f, at(ring, 0.0)) }
        CoreShape.DASHES -> repeat(12) { if (!broken || it % 3 == 0) arc(it * 30f - 90, 14f, radius * 0.06f) }
        CoreShape.PETALS -> repeat(8) { i -> if (!broken || i % 2 == 0) rotate(i * 45f) { drawOval(color, Offset(center.x - radius * 0.1f, center.y - radius * 0.76f), Size(radius * 0.2f, radius * 0.27f), style = Stroke(radius * 0.028f)) } }
        CoreShape.BLADES -> repeat(6) { i ->
            if (!broken || i % 2 == 0) rotate(i * 60f) {
                drawPath(Path().apply { moveTo(center.x - radius * 0.05f, center.y - radius * 0.5f); lineTo(center.x + radius * 0.17f, center.y - radius * 0.72f); lineTo(center.x + radius * 0.07f, center.y - radius * 0.5f); close() }, color)
            }
        }
        else -> Unit // The forms draw everything themselves.
    }
}

/** Small lights that circle the core. */
internal fun DrawScope.particles(count: Int, radius: Float, turn: Float, color: Color) = repeat(count) { i ->
    val far = 0.45f + 0.5f * ((i * 37) % 100) / 100f
    val fast = if (i % 2 == 0) 1 else -1
    drawCircle(color.copy(alpha = 0.35f + 0.4f * ((i * 53) % 100) / 100f), radius * (0.009f + 0.006f * (i % 3)), at(radius * far, i * 0.618034 + turn * fast))
}

/** What a holiday adds around the rings. */
internal fun DrawScope.ornaments(festive: Festive, radius: Float, beat: Float, bright: Color, metal: Color) {
    val flicker = sin(beat * 24 * PI).toFloat()
    when (festive.holiday) {
        Holiday.HANUKKAH -> repeat(9) { i ->
            // Nine lights in a bow above the core. The middle one lights the others, from the right.
            val place = at(radius * if (i == 4) 0.97f else 0.9f, (i - 4) * 0.055)
            drawLine(metal, place, place + Offset(0f, radius * 0.09f), radius * 0.025f, StrokeCap.Round)
            val order = if (i > 4) 8 - i + 1 else 8 - i
            if (i == 4 || order <= festive.step) drawCircle(Color(0xFFFFC861), radius * (0.034f + 0.005f * flicker * if (i % 2 == 0) 1 else -1), place - Offset(0f, radius * 0.025f))
        }
        Holiday.PURIM -> repeat(26) { i ->
            val fall = (beat * 2 + i * 0.137f).mod(1f)
            val color = listOf(Color(0xFFFFD166), Color(0xFF4CD7A0), Color(0xFFFF6B9A), Color(0xFF6BA8FF))[i % 4]
            val place = Offset(center.x + radius * 0.94f * sin(i * 2.4).toFloat(), center.y - radius + 2 * radius * fall)
            if ((place - center).getDistance() in radius * 0.4f..radius * 0.98f) rotate(i * 40f + beat * 720, place) { drawRect(color.copy(alpha = 0.9f), place, Size(radius * 0.045f, radius * 0.022f)) }
        }
        Holiday.PASSOVER -> repeat(6) { i ->
            val place = at(radius * 0.92f, i / 6.0 + 0.083)
            repeat(5) { petal -> drawCircle(Color(0xFFFFC4D6), radius * 0.022f, place + way(petal * 2 * PI / 5 + beat * 2 * PI) * (radius * 0.032f)) }
            drawCircle(Color(0xFFFFE08A), radius * 0.017f, place)
        }
        Holiday.INDEPENDENCE -> repeat(3) { i ->
            val open = (beat * 3 + i / 3f).mod(1f)
            val place = at(radius * 0.86f, i / 3.0 + 0.12)
            repeat(10) { ray -> val to = way(ray * 2 * PI / 10); drawLine((if (ray % 2 == 0) bright else Color.White).copy(alpha = 1 - open), place + to * (radius * 0.1f * open), place + to * (radius * 0.14f * open), radius * 0.012f, StrokeCap.Round) }
        }
        Holiday.NEW_YEAR -> repeat(12) { i ->
            val place = at(radius * 0.91f, i / 12.0)
            val cell = Path().apply { repeat(6) { side -> (place + way(side * PI / 3) * (radius * 0.055f)).let { if (side == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }
            if (((i / 12f) - beat).mod(1f) < 0.34f) drawPath(cell, bright.copy(alpha = 0.75f)) else drawPath(cell, metal.copy(alpha = 0.6f), style = Stroke(radius * 0.012f))
        }
        Holiday.BIRTHDAY -> repeat(12) { i -> drawCircle((if (i % 2 == 0) metal else Color.White).copy(alpha = 0.6f + 0.4f * sin(beat * 12 * PI + i).toFloat().coerceIn(-1f, 1f)), radius * 0.024f, at(radius * 0.94f, i / 12.0)) }
    }
}
