package app.ultron.assistant.ui.core

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** A running timer as a ring. Only a view: the timer itself rings with AlarmManager. */
data class RingTimer(val name: String, val at: Long, val length: Long, val paused: Long?) {
    fun left(now: Long) = (paused ?: (at - now)).coerceAtLeast(0)
    fun part(now: Long) = if (length <= 0) 0f else (left(now).toFloat() / length).coerceIn(0f, 1f)
    fun clock(now: Long): String { val all = (left(now) + 999) / 1_000; return if (all >= 3_600) "%d:%02d:%02d".format(java.util.Locale.ROOT, all / 3_600, all / 60 % 60, all % 60) else "%d:%02d".format(java.util.Locale.ROOT, all / 60, all % 60) }
}

@Singleton
class TimerRings @Inject constructor(private val schedule: Scheduler, private val settings: SettingsStore, @param:MainScope private val scope: CoroutineScope) {
    fun begin() { scope.launch {
        combine(schedule.items, settings.settings.map { it.timerRings }.distinctUntilChanged()) { all, on -> if (on) all.filter { it.kind == Kind.TIMER }.map(::ring) else emptyList() }.collect { shown.value = it.sortedBy { ring -> ring.at }.take(MOST) }
    } }
    private fun ring(timer: Scheduled) = RingTimer(timer.label, timer.at, timer.seconds * 1_000, timer.pausedMillis)

    companion object {
        const val MOST = 3
        /** Every core on the screen looks here. */
        val shown = MutableStateFlow<List<RingTimer>>(emptyList())
    }
}

internal val RING_COLORS = listOf(Color(0xFFFF5A4D), Color(0xFFE8E8EA), Color(0xFFFFB454))
private const val FIRST = 0.975f
private const val STEP = 0.05f

/** Goes over the whole core. A touch on the rings shows the names, and a touch inside still belongs to the core. */
@Composable
internal fun BoxScope.TimerRingsOver(size: Dp) {
    val rings by TimerRings.shown.collectAsStateWithLifecycle()
    if (rings.isEmpty()) return
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var names by remember { mutableStateOf(false) }
    // A long timer hardly moves, so it need not be drawn many times a second.
    LaunchedEffect(rings) { while (true) { now = System.currentTimeMillis(); if (rings.all { it.paused != null }) break; delay(if (rings.minOf { it.length } < 120_000) 100 else 1_000) } }
    LaunchedEffect(names) { if (names) { delay(6_000); names = false } }
    val label = rings.map { stringResource(R.string.rings_left, it.name.takeIf { _ -> !locked(context) }.orEmpty().ifEmpty { stringResource(R.string.rings_timer) }, it.clock(now)) }.joinToString()
    Canvas(Modifier.size(size).semantics { contentDescription = label }.pointerInput(rings.size) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val half = this.size.width / 2f
            val far = hypot(down.position.x - half, down.position.y - half) / half
            if (far < FIRST - STEP * rings.size - 0.03f || far > 1.05f) return@awaitEachGesture
            down.consume()
            waitForUpOrCancellation()?.let { it.consume(); names = true }
        }
    }) {
        val radius = this.size.minDimension / 2
        rings.forEachIndexed { i, ring ->
            val at = radius * (FIRST - STEP * i); val color = RING_COLORS[i % RING_COLORS.size].copy(alpha = if (ring.paused != null) 0.45f else 0.95f)
            drawCircle(color.copy(alpha = 0.14f), at, style = Stroke(radius * 0.028f))
            drawArc(color, -90f, 360f * ring.part(now), false, center - Offset(at, at), Size(at * 2, at * 2), style = Stroke(radius * 0.028f, cap = StrokeCap.Round))
        }
    }
    // Names are private next to a locked phone.
    if (names) Column(Modifier.align(Alignment.BottomCenter).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        rings.forEachIndexed { i, ring -> Text((ring.name.takeIf { !locked(context) }.orEmpty().ifEmpty { stringResource(R.string.rings_timer) }) + " · " + ring.clock(now), color = RING_COLORS[i % RING_COLORS.size]) }
    }
}

private fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

/** The same rings as a still picture, for the widget. */
internal fun ringsPicture(rings: List<RingTimer>, now: Long, side: Int = 220): Bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { picture ->
    val canvas = android.graphics.Canvas(picture); val radius = side / 2f
    val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = radius * 0.05f; strokeCap = android.graphics.Paint.Cap.ROUND }
    rings.forEachIndexed { i, ring ->
        val at = radius * (0.95f - 0.075f * i); val box = android.graphics.RectF(radius - at, radius - at, radius + at, radius + at)
        val color = RING_COLORS[i % RING_COLORS.size]; val whole = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
        pen.color = whole; pen.alpha = 40; canvas.drawArc(box, 0f, 360f, false, pen)
        pen.alpha = if (ring.paused != null) 120 else 245; canvas.drawArc(box, -90f, 360f * ring.part(now), false, pen)
    }
}
