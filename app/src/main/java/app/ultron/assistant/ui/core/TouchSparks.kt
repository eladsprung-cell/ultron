package app.ultron.assistant.ui.core

import android.animation.ValueAnimator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel

private class Spark(val at: Offset, val angle: Float, val speed: Float, val size: Float, val soft: Boolean) { /** The time of its first frame. */ var born = -1L }
private const val LIFE = 450_000_000L
private const val MOST = 48

/** Small sparks where a finger touches. They only look: every touch still reaches what is under it. Nothing runs while no spark is alive. */
fun Modifier.touchSparks(on: Boolean, bright: Color, soft: Color): Modifier = if (!on) this else composed {
    val sparks = remember { ArrayDeque<Spark>() }
    var frame by remember { mutableLongStateOf(0L) }
    /** Keeps a touch until it was seen, whatever moment it came in. */
    val touches = remember { Channel<Unit>(Channel.CONFLATED) }
    var alive by remember { mutableStateOf(false) }
    // Always there, and asleep until a touch. An effect that ended with the last spark did not start again when a finger came down in that same moment, and the new sparks stood still.
    LaunchedEffect(Unit) {
        for (touch in touches) {
            alive = true
            while (sparks.isNotEmpty()) withFrameNanos { now ->
                for (one in sparks) if (one.born < 0) one.born = now
                while (sparks.isNotEmpty() && now - sparks.first().born > LIFE) sparks.removeFirst()
                frame = now
            }
            alive = false
        }
    }
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                for (one in event.changes) if (one.changedToDownIgnoreConsumed() && ValueAnimator.areAnimatorsEnabled()) {
                    repeat(8) {
                        if (sparks.size >= MOST) sparks.removeFirst()
                        sparks += Spark(one.position, Random.nextFloat() * 6.283f, 26f + Random.nextFloat() * 34f, 1.2f + Random.nextFloat() * 1.6f, it % 2 == 0)
                    }
                    touches.trySend(Unit)
                }
            }
        }
    }.drawWithContent {
        drawContent()
        val now = frame
        if (alive) for (one in sparks) {
            val part = ((if (one.born < 0) 0L else now - one.born).toFloat() / LIFE).coerceIn(0f, 1f); val way = one.speed.dp.toPx() * (1 - (1 - part) * (1 - part))
            val at = Offset(one.at.x + cos(one.angle) * way, one.at.y + sin(one.angle) * way); val color = if (one.soft) soft else bright
            drawCircle(color.copy(alpha = 0.25f * (1 - part)), one.size.dp.toPx() * 2.6f, at)
            drawCircle(color.copy(alpha = 1 - part), one.size.dp.toPx() * (1 - part / 2), at)
        }
    }
}
