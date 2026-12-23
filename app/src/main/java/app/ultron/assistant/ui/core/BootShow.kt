package app.ultron.assistant.ui.core

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.ultron.assistant.ui.theme.UltronColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The core powers up: a spark, three silver arcs that lock into place, and the ember. Under two seconds, and a tap skips it. */
@Composable
fun BootShow(onEnd: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (ValueAnimator.areAnimatorsEnabled()) progress.animateTo(1f, tween(BOOT_MILLIS, easing = LinearEasing))
        onEnd()
    }
    // A picture only. Whoever uses TalkBack hears the screen below, which is already there.
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }.pointerInput(Unit) { detectTapGestures { onEnd() } }) { boot(progress.value) }
}

const val BOOT_MILLIS = 1_700

private fun part(now: Float, from: Float, to: Float) = ((now - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private fun DrawScope.boot(now: Float) {
    val leaving = 1 - part(now, 0.85f, 1f)
    drawRect(UltronColors.NearBlack.copy(alpha = leaving))
    val radius = size.minDimension * 0.3f
    // The spark races down the middle and wakes the ember.
    val fall = part(now, 0f, 0.25f)
    if (fall < 1) drawLine(UltronColors.Red.copy(alpha = 1 - fall * 0.5f), Offset(center.x, 0f), Offset(center.x, center.y * fall), radius * 0.02f, StrokeCap.Round)
    val ember = part(now, 0.2f, 0.6f)
    val burst = part(now, 0.6f, 0.85f)
    if (ember > 0) {
        drawCircle(Brush.radialGradient(listOf(UltronColors.Red.copy(alpha = 0.6f * ember * leaving), Color.Transparent), center, radius * (1 + burst)), radius * (1 + burst))
        drawCircle(UltronColors.DeepRed.copy(alpha = leaving), radius * 0.3f * ember)
        drawCircle(UltronColors.Red.copy(alpha = leaving), radius * 0.22f * ember)
        drawCircle(UltronColors.White.copy(alpha = 0.9f * ember * leaving), radius * 0.07f * ember)
    }
    repeat(3) { i ->
        val arc = part(now, 0.25f + i * 0.08f, 0.55f + i * 0.08f)
        if (arc > 0) rotate((1 - arc) * -160f + i * 120f) {
            drawArc(UltronColors.Silver.copy(alpha = arc * leaving), -90f, 98f * arc, false, center - Offset(radius * 0.64f, radius * 0.64f), Size(radius * 1.28f, radius * 1.28f), style = Stroke(radius * 0.055f, cap = StrokeCap.Round))
        }
    }
    val ticks = (48 * part(now, 0.35f, 0.7f)).toInt()
    repeat(ticks) { i ->
        val way = (2 * PI * i / 48 - PI / 2).let { Offset(cos(it).toFloat(), sin(it).toFloat()) }
        drawLine(UltronColors.Red.copy(alpha = 0.75f * leaving), center + way * (radius * 0.77f), center + way * (radius * 0.82f), radius * 0.014f, StrokeCap.Round)
    }
    if (burst > 0 && burst < 1) drawCircle(UltronColors.Ember.copy(alpha = 0.7f * (1 - burst)), radius * (0.4f + 0.9f * burst), style = Stroke(radius * 0.02f))
}
