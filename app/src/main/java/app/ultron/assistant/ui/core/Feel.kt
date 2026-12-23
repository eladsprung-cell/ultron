package app.ultron.assistant.ui.core

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import app.ultron.assistant.core.look.Feeling
import app.ultron.assistant.core.look.Feelings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The feeling that shows now and how much of it, from 0 to 1. */
internal class Mood(val feeling: Feeling?, val much: Float) {
    private fun of(which: Feeling, all: Float) = if (feeling == which) 1 + (all - 1) * much else 1f
    val speed get() = of(Feeling.HAPPY, 1.5f) * of(Feeling.SLEEPY, 0.45f) * of(Feeling.FOCUSED, 1.3f) * of(Feeling.PROUD, 0.8f)
    val light get() = of(Feeling.SLEEPY, 0.7f)
    /** Proud stands taller, sleepy sinks a little. */
    val wide get() = of(Feeling.PROUD, 1.05f) * of(Feeling.FOCUSED, 0.95f)
    val high get() = of(Feeling.PROUD, 1.05f) * of(Feeling.SLEEPY, 0.92f) * of(Feeling.FOCUSED, 0.95f)
    /** A tilted head, in degrees. */
    fun lean(beat: Float) = if (feeling == Feeling.CONFUSED) 11f * much * sin(beat * 8 * PI).toFloat() else 0f
    fun tint(color: Color) = when (feeling) {
        Feeling.HAPPY -> lerp(color, Color(0xFFFF8A5B), 0.45f * much)
        Feeling.PROUD -> lerp(color, Color(0xFFF2B21B), 0.6f * much)
        Feeling.CONFUSED -> lerp(color, Color(0xFF9A86C8), 0.45f * much)
        Feeling.SLEEPY -> lerp(color, Color(0xFF6B2A33), 0.4f * much)
        else -> color
    }
}

private val Calm = Mood(null, 0f)

@Composable
internal fun rememberMood(on: Boolean, state: CoreState, night: Boolean): Mood {
    if (!on) return Calm
    var felt by remember { mutableStateOf<Feeling?>(null) }
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val began = System.currentTimeMillis()
        Feelings.now.collect { now ->
            // What happened before this screen was open is over.
            if (now == null || now.at + now.feeling.millis < System.currentTimeMillis() || now.at < began - 1_500) return@collect
            felt = now.feeling
            delay(now.at + now.feeling.millis - System.currentTimeMillis())
            felt = null
        }
    }
    LaunchedEffect(state) { long = false; if (state == CoreState.THINKING) { delay(4_000); long = true } }
    val target = when {
        long -> Feeling.FOCUSED
        felt != null && (state == CoreState.IDLE || state == CoreState.SPEAKING) -> felt
        night && state == CoreState.IDLE -> Feeling.SLEEPY
        else -> null
    }
    // While it fades, the old feeling still has to be known.
    var shown by remember { mutableStateOf<Feeling?>(null) }
    if (target != null && target != shown) shown = target
    val much by animateFloatAsState(if (target == null) 0f else 1f, tween(450), label = "feeling")
    return if (much == 0f) Calm else Mood(shown, much)
}

/** A small sign of the feeling, for every form of the core. */
internal fun DrawScope.feel(mood: Mood, radius: Float, beat: Float, color: Color, metal: Color) {
    val much = mood.much
    when (mood.feeling) {
        // A rising arc of light under the core.
        Feeling.HAPPY -> {
            val ring = radius * 0.9f
            drawArc(color.copy(alpha = 0.85f * much), 90f - 42f * much, 84f * much, false, center - Offset(ring, ring), Size(ring * 2, ring * 2), style = Stroke(radius * 0.03f, cap = StrokeCap.Round))
        }
        // Three dots that do not agree on a way.
        Feeling.CONFUSED -> repeat(3) { i ->
            val angle = -PI / 2 + (i - 1) * 0.35 + 0.5 * sin(beat * 6 * PI + i * 2.1)
            drawCircle(metal.copy(alpha = 0.9f * much), radius * 0.028f, center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (radius * 0.92f))
        }
        // Long and short rays, like a medal.
        Feeling.PROUD -> repeat(12) { i ->
            val angle = 2 * PI * i / 12 - PI / 2
            val way = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(color.copy(alpha = 0.8f * much), center + way * (radius * 0.84f), center + way * (radius * (0.84f + (if (i % 2 == 0) 0.14f else 0.07f) * much)), radius * 0.022f, StrokeCap.Round)
        }
        // A slow breath that sinks.
        Feeling.SLEEPY -> {
            val breath = (beat * 2).mod(1f)
            drawCircle(color.copy(alpha = 0.25f * (1 - breath) * much), radius * 0.05f, center + Offset(radius * (0.45f + 0.2f * breath), -radius * (0.45f + 0.4f * breath)))
        }
        // One thin ring that closes in.
        Feeling.FOCUSED -> {
            val near = (beat * 5).mod(1f)
            drawCircle(metal.copy(alpha = 0.6f * near * much), radius * (0.95f - 0.5f * near), style = Stroke(radius * 0.012f))
        }
        null -> Unit
    }
}
