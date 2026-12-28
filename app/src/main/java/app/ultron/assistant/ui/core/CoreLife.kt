package app.ultron.assistant.ui.core

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultron.assistant.ui.theme.lookParts
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What is going on around Ultron. [song] is only compared with the one before, to notice a change. */
data class Around(val battery: Float = 1f, val charging: Boolean = false, val night: Boolean = false, val playing: Boolean = false, val song: String = "")

internal fun isNight(hour: Int) = hour >= 22 || hour < 6

/** Looks only while the core is on the screen. Android gives no beats without recording, so music is only play, pause and a new song. */
@Composable
internal fun rememberAround(living: Boolean): Around {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var around by remember { mutableStateOf(Around()) }
    LaunchedEffect(living, owner) {
        if (!living) { around = Around(); return@LaunchedEffect }
        val players = context.lookParts()?.players()
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                around = withContext(Dispatchers.Default) {
                    val now = runCatching { players?.now() }.getOrNull()
                    battery(context).copy(night = isNight(LocalTime.now().hour), playing = now?.playing == true, song = now?.title.orEmpty())
                }
                delay(LOOK_MILLIS)
            }
        }
    }
    return around
}

private fun battery(context: Context): Around {
    val state = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() ?: return Around()
    val level = state.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    return Around(if (level < 0) 1f else level / state.getIntExtra(BatteryManager.EXTRA_SCALE, 100).toFloat(), state.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
}

/** Everything that changes from picture to picture. It is read only while drawing, so nothing else is made again. */
internal class Motion {
    var frame by mutableLongStateOf(0L)
    var turn = 0f
    var pulse = 0f
    var beat = 0f
    var level = 0f
    /** Goes from 1 to 0 after a new song starts. */
    var flare = 0f
    /** Goes from 1 to 0 during a celebration. */
    var party = 0f
    private var phase = 0f
    /** The ball of points: how far it turned, and how much of each state it shows, so that one flows into the next. */
    var spin = 0f
    var think = 0f
    var speak = 0f
    var broken = 0f
    private var haste = 1f

    fun step(millis: Long, state: CoreState, speed: Float, loud: Float) {
        turn = (turn + millis / state.turnMillis.toFloat() * speed).mod(1f)
        phase = (phase + millis / (2f * state.pulseMillis) * speed).mod(1f)
        pulse = (1 - kotlin.math.cos(phase * 2 * Math.PI)).toFloat() / 2
        beat = (beat + millis / 12_000f).mod(1f)
        // Up at once, down slowly, so that it looks like a voice and not like noise.
        level = if (loud > level) level + (loud - level) * 0.6f else level + (loud - level) * (millis / 140f).coerceAtMost(1f)
        flare = (flare - millis / 1_600f).coerceAtLeast(0f)
        party = (party - millis / 3_200f).coerceAtLeast(0f)
        val ease = (millis / 260f).coerceAtMost(1f)
        fun toward(now: Float, goal: Boolean) = now + ((if (goal) 1f else 0f) - now) * ease
        think = toward(think, state == CoreState.THINKING)
        speak = toward(speak, state == CoreState.SPEAKING)
        broken = toward(broken, state == CoreState.ERROR)
        haste += ((when (state) { CoreState.THINKING -> 6f; CoreState.LISTENING -> 2.2f; CoreState.SPEAKING -> 1.6f; CoreState.ERROR -> 0.3f; else -> 1f }) - haste) * ease
        spin = (spin + millis / 26_000f * speed * haste).mod(1f)
        frame++
    }
}

/** Nothing moves when it is not visible, or when the user removed animations in Android. A quiet core needs fewer pictures. */
@Composable
internal fun rememberMotion(state: CoreState, moving: Boolean, speed: Float, loud: () -> Float): Motion {
    val motion = remember { Motion() }
    val owner = LocalLifecycleOwner.current
    val now by rememberUpdatedState(state)
    val fast by rememberUpdatedState(speed)
    val level by rememberUpdatedState(loud)
    LaunchedEffect(moving, owner) {
        if (!moving) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!ValueAnimator.areAnimatorsEnabled()) return@repeatOnLifecycle
            var last = 0L
            while (true) {
                withInfiniteAnimationFrameMillis { time ->
                    motion.step(if (last == 0L) 0 else (time - last).coerceAtMost(100), now, fast, level())
                    last = time
                }
                if (motion.party == 0f && (now == CoreState.IDLE || now == CoreState.ERROR)) delay(CALM_MILLIS)
            }
        }
    }
    return motion
}

private const val LOOK_MILLIS = 3_000L
/** About 25 pictures in a second. */
private const val CALM_MILLIS = 28L
