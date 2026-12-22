package app.ultron.assistant.ui.core

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import app.ultron.assistant.ui.theme.UltronColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class CoreState(@param:StringRes val label: Int, internal val turnMillis: Int, internal val pulseMillis: Int) {
    IDLE(R.string.core_idle, 24_000, 3_200),
    LISTENING(R.string.core_listening, 12_000, 700),
    THINKING(R.string.core_thinking, 1_800, 1_400),
    SPEAKING(R.string.core_speaking, 12_000, 420),
    ERROR(R.string.core_error, 60_000, 1_100),
}

/** Ultron's symbol: a red ember inside three silver arcs, circled by ticks. */
@Composable
fun UltronCore(state: CoreState, modifier: Modifier = Modifier, size: Dp = 220.dp) {
    val label = stringResource(state.label)
    val transition = rememberInfiniteTransition(label = "core")
    val turn by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(state.turnMillis, easing = LinearEasing)), label = "turn",
    )
    val pulse by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(state.pulseMillis), RepeatMode.Reverse), label = "pulse",
    )
    Canvas(modifier.size(size).semantics { contentDescription = label }) {
        val radius = this.size.minDimension / 2
        val color = if (state == CoreState.ERROR) UltronColors.Amber else UltronColors.Red
        glow(radius, color, 0.25f + 0.2f * pulse)
        ticks(state, radius, color, turn, pulse)
        arcs(state, radius, turn)
        if (state == CoreState.SPEAKING) ripples(radius, turn)
        ember(state, radius, color, pulse)
    }
}

private fun DrawScope.glow(radius: Float, color: Color, alpha: Float) = drawCircle(
    Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius),
    radius,
)

private fun DrawScope.ticks(state: CoreState, radius: Float, color: Color, turn: Float, pulse: Float) {
    val count = 48
    repeat(count) { i ->
        val angle = 2 * PI * i / count
        val wave = abs(sin(angle * 3 + turn * 2 * PI)).toFloat()
        val length = radius * when (state) {
            CoreState.LISTENING -> 0.04f + 0.13f * wave * (0.35f + 0.65f * pulse)
            CoreState.THINKING -> if ((i / count.toFloat() - turn).mod(1f) > 0.75f) 0.12f else 0.03f
            else -> 0.04f
        }
        val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val start = radius * 0.77f
        drawLine(
            color.copy(alpha = 0.75f),
            center + direction * start,
            center + direction * (start + length),
            strokeWidth = radius * 0.014f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.arcs(state: CoreState, radius: Float, turn: Float) {
    val ring = radius * 0.64f
    // The broken ring makes the error state recognisable without relying on colour.
    val sweep = if (state == CoreState.ERROR) 42f else 98f
    rotate(turn * 360f) {
        repeat(3) { i ->
            drawArc(
                UltronColors.Silver,
                startAngle = i * 120f - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = center - Offset(ring, ring),
                size = Size(ring * 2, ring * 2),
                style = Stroke(radius * 0.055f, cap = StrokeCap.Round),
            )
        }
    }
}

private fun DrawScope.ripples(radius: Float, turn: Float) = repeat(3) { i ->
    val progress = (turn * 12 + i / 3f).mod(1f)
    drawCircle(
        UltronColors.Ember.copy(alpha = 0.7f * (1 - progress)),
        radius * (0.36f + 0.22f * progress),
        style = Stroke(radius * 0.018f),
    )
}

private fun DrawScope.ember(state: CoreState, radius: Float, color: Color, pulse: Float) {
    val strength = if (state == CoreState.IDLE) 0.03f else 0.07f
    val size = radius * (0.36f + strength * pulse)
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFFFFE9E4),
            0.35f to color,
            1f to UltronColors.DeepRed,
            center = center,
            radius = size,
        ),
        size,
    )
}
