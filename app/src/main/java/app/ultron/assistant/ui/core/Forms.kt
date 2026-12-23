package app.ultron.assistant.ui.core

import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.looks.LookState
import app.ultron.assistant.core.looks.Readable
import app.ultron.assistant.ui.theme.Palette
import app.ultron.assistant.ui.theme.UltronColors
import app.ultron.assistant.ui.theme.paletteOf
import app.ultron.assistant.ui.theme.rgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The forms take the place of the whole core, not only of its rings. */
internal val CoreShape.isForm get() = this == CoreShape.VISOR || this == CoreShape.ORBITS || this == CoreShape.WAVES

internal fun DrawScope.form(shape: CoreShape, state: CoreState, radius: Float, color: Color, palette: Palette, metal: Color, motion: Motion) = when (shape) {
    CoreShape.VISOR -> visor(state, radius, color, palette, metal, motion)
    CoreShape.ORBITS -> orbits(state, radius, color, palette, metal, motion)
    else -> waves(state, radius, color, metal, motion)
}

/** One wide pane of glass with a light in it. There is no face around it. */
private fun DrawScope.visor(state: CoreState, radius: Float, color: Color, palette: Palette, metal: Color, motion: Motion) {
    val wide = radius * 0.86f; val high = radius * 0.3f; val round = CornerRadius(high, high)
    val corner = center - Offset(wide, high); val size = Size(wide * 2, high * 2)
    drawRoundRect(Brush.verticalGradient(listOf(palette.deep, Color.Black), corner.y, corner.y + high * 2), corner, size, round)
    drawRoundRect(metal, corner, size, round, style = Stroke(radius * 0.045f))
    val inside = wide * 0.72f
    when (state) {
        CoreState.ERROR -> {
            // A crack through the glass, so that it is seen without the color.
            val crack = Path().apply { moveTo(center.x - radius * 0.1f, center.y - high); lineTo(center.x + radius * 0.06f, center.y - high * 0.2f); lineTo(center.x - radius * 0.08f, center.y + high * 0.15f); lineTo(center.x + radius * 0.1f, center.y + high) }
            drawLine(color, center - Offset(inside, 0f), center - Offset(inside * 0.35f, 0f), radius * 0.06f, StrokeCap.Round)
            drawLine(color, center + Offset(inside * 0.35f, 0f), center + Offset(inside, 0f), radius * 0.06f, StrokeCap.Round)
            drawPath(crack, metal, style = Stroke(radius * 0.03f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        CoreState.THINKING -> {
            // The light looks from side to side.
            val x = inside * 0.78f * sin(motion.turn * 2 * PI).toFloat()
            repeat(4) { i -> drawLine(color.copy(alpha = 0.9f - 0.2f * i), center + Offset(x - radius * (0.12f + 0.05f * i), 0f), center + Offset(x + radius * (0.12f + 0.05f * i), 0f), radius * (0.1f + 0.05f * i) * (1 - 0.12f * i), StrokeCap.Round) }
        }
        CoreState.SPEAKING, CoreState.LISTENING -> {
            val bars = 13
            repeat(bars) { i ->
                val far = abs(i - bars / 2) / (bars / 2f)
                val wave = abs(sin(motion.beat * 14 * PI + i * 0.9)).toFloat()
                val part = if (state == CoreState.LISTENING) 0.12f + 0.15f * motion.pulse * (1 - far) + 0.6f * motion.level * wave else 0.14f + 0.35f * wave * (1 - 0.6f * far) + 0.4f * motion.level * wave
                val x = center.x + inside * (i - bars / 2) / (bars / 2f); val tall = high * part.coerceAtMost(0.8f)
                drawLine(color, Offset(x, center.y - tall), Offset(x, center.y + tall), radius * 0.05f, StrokeCap.Round)
            }
        }
        CoreState.IDLE -> { val half = inside * (0.45f + 0.12f * motion.pulse); drawLine(color.copy(alpha = color.alpha * 0.45f), center - Offset(half, 0f), center + Offset(half, 0f), radius * 0.13f, StrokeCap.Round); drawLine(palette.soft.copy(alpha = color.alpha), center - Offset(half * 0.9f, 0f), center + Offset(half * 0.9f, 0f), radius * 0.045f, StrokeCap.Round) }
    }
}

/** Three rings that lean on each other, like the paths of small planets. */
private fun DrawScope.orbits(state: CoreState, radius: Float, color: Color, palette: Palette, metal: Color, motion: Motion) {
    val broken = state == CoreState.ERROR
    val open = when (state) { CoreState.LISTENING -> 0.42f + 0.1f * motion.pulse + 0.3f * motion.level; CoreState.SPEAKING -> 0.34f + 0.35f * motion.level + 0.06f * motion.pulse; else -> 0.34f + 0.03f * motion.pulse }.coerceAtMost(0.8f)
    val long = radius * 0.84f
    repeat(3) { i ->
        rotate(i * 60f + if (broken) 12f * i else motion.turn * 360f * (if (state == CoreState.THINKING) 1f else 0.5f)) {
            scale(1f, open) {
                val corner = center - Offset(long, long); val size = Size(long * 2, long * 2)
                drawArc(if (i == 0) color else metal, if (broken) 30f else 0f, if (broken) 210f else 360f, false, corner, size, style = Stroke(radius * 0.04f, cap = StrokeCap.Round))
            }
            // One light on each path.
            val at = 2 * PI * (motion.beat * (if (state == CoreState.IDLE) 1 else 3) + i / 3.0)
            if (!broken) drawCircle(palette.soft, radius * 0.045f, center + Offset(long * kotlin.math.cos(at).toFloat(), long * open * sin(at).toFloat()))
        }
    }
    val size = radius * (0.15f + 0.03f * motion.pulse + 0.08f * motion.level)
    drawCircle(Brush.radialGradient(listOf(palette.soft, color, palette.deep), center, size), size)
}

/** Three lines of sound inside a thin ring. An error is flat, with a gap. */
private fun DrawScope.waves(state: CoreState, radius: Float, color: Color, metal: Color, motion: Motion) {
    drawCircle(metal, radius * 0.88f, style = Stroke(radius * 0.028f))
    val half = radius * 0.72f
    if (state == CoreState.ERROR) {
        drawLine(color, center - Offset(half, 0f), center - Offset(radius * 0.16f, 0f), radius * 0.05f, StrokeCap.Round)
        drawLine(color, center + Offset(radius * 0.16f, 0f), center + Offset(half, 0f), radius * 0.05f, StrokeCap.Round)
        drawLine(color, center - Offset(0f, radius * 0.16f), center + Offset(0f, radius * 0.04f), radius * 0.05f, StrokeCap.Round); drawCircle(color, radius * 0.03f, center + Offset(0f, radius * 0.15f))
        return
    }
    val height = when (state) { CoreState.LISTENING -> 0.1f + 0.06f * motion.pulse + 0.5f * motion.level; CoreState.SPEAKING -> 0.2f + 0.45f * motion.level; CoreState.THINKING -> 0.14f; else -> 0.06f + 0.03f * motion.pulse }.coerceAtMost(0.6f) * radius
    repeat(3) { line ->
        val path = Path()
        for (i in 0..48) {
            val x = i / 48f * 2 - 1
            // Quiet at the ends, and while thinking one hump that runs along the line.
            val shape = if (state == CoreState.THINKING) kotlin.math.exp(-18.0 * (x - (motion.turn * 2.6f - 1.3f)).let { it * it }).toFloat() * 2.2f else (1 - x * x).let { it * it }
            val y = center.y + height * shape * sin(x * (2.5 + line) * PI + motion.beat * (6 + 2 * line) * 2 * PI + line).toFloat() * (1 - 0.25f * line)
            if (i == 0) path.moveTo(center.x + half * x, y) else path.lineTo(center.x + half * x, y)
        }
        drawPath(path, if (line == 1) metal.copy(alpha = 0.7f) else color.copy(alpha = color.alpha * (1 - 0.3f * line)), style = Stroke(radius * (0.05f - 0.012f * line), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** One still picture of a form, for the widget. Null when the look has no form. */
internal fun formPicture(theme: CoreTheme?, state: CoreState, side: Int = 256): Bitmap? {
    if (theme == null || !theme.shape.isForm) return null
    val own = theme.state(LookState.valueOf(state.name)).color
    val palette = paletteOf(own ?: theme.color)
    val picture = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val still = Motion().apply { turn = 0.12f; beat = 0.17f; pulse = 0.6f; level = if (state == CoreState.SPEAKING || state == CoreState.LISTENING) 0.5f else 0f }
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture.asImageBitmap()), Size(side.toFloat(), side.toFloat())) {
        form(theme.shape, state, side / 2f, if (state == CoreState.ERROR && own == null) UltronColors.Amber else palette.bright, palette, rgb(Readable.bright(theme.metal)), still)
    }
    return picture
}
