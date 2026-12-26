package app.ultron.watch

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val Red = Color(0xFFE5322D)
internal val DeepRed = Color(0xFF6E1118)
internal val Silver = Color(0xFFC9CDD2)
internal val Amber = Color(0xFFFFB74D)

enum class CoreMood { IDLE, THINKING, SPEAKING, PROBLEM }

/** The same core as on the phone, simpler. It only moves while something happens, to save the battery. */
@Composable
fun Core(mood: CoreMood, modifier: Modifier = Modifier) {
    if (mood == CoreMood.THINKING || mood == CoreMood.SPEAKING) {
        val turn = rememberInfiniteTransition(label = "core").animateFloat(0f, 1f, infiniteRepeatable(tween(if (mood == CoreMood.THINKING) 2400 else 6000, easing = LinearEasing)), label = "turn")
        Canvas(modifier) { core(mood, turn.value) }
    } else {
        Canvas(modifier) { core(mood, 0f) }
    }
}

private fun DrawScope.core(mood: CoreMood, turn: Float) {
    val radius = size.minDimension / 2
    val color = if (mood == CoreMood.PROBLEM) Amber else Red
    val pulse = (sin(turn * 6 * PI).toFloat() + 1) / 2
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center, radius), radius)
    repeat(48) { i ->
        val angle = 2 * PI * i / 48
        val length = radius * when (mood) {
            CoreMood.THINKING -> if ((i / 48f - turn).mod(1f) > 0.75f) 0.13f else 0.03f
            CoreMood.SPEAKING -> 0.04f + 0.07f * pulse
            else -> 0.05f
        }
        val way = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        drawLine(color.copy(alpha = 0.8f), center + way * (radius * 0.79f), center + way * (radius * 0.79f + length), radius * 0.02f, StrokeCap.Round)
    }
    val ring = radius * 0.64f
    // The broken ring shows a problem without relying on the color.
    rotate(turn * 360f) {
        repeat(3) { i -> drawArc(Silver, i * 120f - 90f, if (mood == CoreMood.PROBLEM) 42f else 98f, false, center - Offset(ring, ring), Size(ring * 2, ring * 2), style = Stroke(radius * 0.06f, cap = StrokeCap.Round)) }
    }
    val ember = radius * (0.37f + 0.05f * pulse * if (mood == CoreMood.SPEAKING) 1f else 0f)
    drawCircle(Brush.radialGradient(0f to Color(0xFFFFE9E4), 0.35f to color, 1f to DeepRed, center = center, radius = ember), ember)
}
