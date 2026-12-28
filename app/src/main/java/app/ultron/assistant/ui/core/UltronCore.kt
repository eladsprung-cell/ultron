package app.ultron.assistant.ui.core

import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.LookState
import app.ultron.assistant.core.looks.Readable
import app.ultron.assistant.ui.theme.dressed
import app.ultron.assistant.ui.theme.paletteOf
import app.ultron.assistant.ui.theme.rgb
import app.ultron.assistant.core.handy.Party
import kotlinx.coroutines.flow.drop
import androidx.lifecycle.repeatOnLifecycle
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import app.ultron.assistant.ui.theme.palette
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.core.speech.VoiceLevel
import app.ultron.assistant.core.persona.Personality
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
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

/** Ultron's symbol: a red ember in a turning ball of linked points, inside three silver arcs, circled by ticks. Every personality moves in its own way. */
@Composable
fun UltronCore(state: CoreState, modifier: Modifier = Modifier, size: Dp = 220.dp, moving: Boolean = true) {
    val label = stringResource(state.label)
    val look = LocalLook.current
    val theme = look.dressed
    val own = theme?.state(LookState.valueOf(state.name))
    val around = rememberAround(look.living && moving)
    val speed = when (look.personality) { Personality.SERIOUS -> 1f; Personality.SARCASTIC -> 1.25f; Personality.VILLAIN -> 0.8f } * (theme?.speed ?: 1f) * (own?.speed ?: 1f) * if (look.living && around.night && state == CoreState.IDLE) 0.6f else 1f
    val dancing = look.dance && look.living && moving && around.playing && state == CoreState.IDLE
    if (dancing) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        LaunchedEffect(owner) { owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { Beat.follow(context) } }
    }
    val mood = rememberMood(look.feelings && moving, state, look.night)
    val motion = rememberMotion(state, moving, speed * mood.speed) {
        if (dancing) Beat.level else if (!look.living) 0f else when (state) { CoreState.LISTENING -> VoiceLevel.user(); CoreState.SPEAKING -> VoiceLevel.ultron(); else -> 0f }
    }
    LaunchedEffect(Unit) { Party.count.drop(1).collect { if (moving) { motion.party = 1f; motion.flare = 1f } } }
    var song by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(around.song, around.playing) {
        if (around.playing && song != null && song != around.song) motion.flare = 1f
        song = around.song.takeIf { around.playing }.orEmpty()
    }
    val tilt = rememberTilt(look.tilt && moving)
    val palette = remember(look, state) { own?.color?.let(::paletteOf) ?: look.palette }
    val metal = theme?.let { rgb(Readable.bright(it.metal)) } ?: UltronColors.Silver
    // In a small core the points would only be noise.
    val alive = look.living && size >= 120.dp
    androidx.compose.foundation.layout.Box(modifier) {
    Canvas(Modifier.size(size).graphicsLayer { if (mood.feeling != null) { scaleX = mood.wide; scaleY = mood.high; rotationZ = mood.lean(motion.beat) }; if (look.tilt) { rotationY = tilt.x * 26f; rotationX = -tilt.y * 26f; cameraDistance = 9f * density } }.semantics { contentDescription = label }) {
        motion.frame // Draws again after every step.
        val radius = this.size.minDimension / 2
        val color = if (state == CoreState.ERROR && own?.color == null) UltronColors.Amber else mood.tint(palette.bright)
        val idle = state == CoreState.IDLE
        // A low battery and the night make a resting core dimmer. It never goes dark.
        val light = if (idle) (0.65f + 0.35f * around.battery) * (if (around.night) 0.8f else 1f) * mood.light else 1f
        // Far things move against the lean and near things with it. That is what gives depth.
        translate(-tilt.x * radius * 0.10f, -tilt.y * radius * 0.10f) { glow(radius, color, (0.25f + 0.2f * motion.pulse + 0.35f * motion.level + 0.3f * motion.flare).coerceAtMost(0.85f) * light * ((theme?.glow ?: 1f) * (own?.glow ?: 1f)).coerceAtMost(1.15f)) }
        val form = theme?.shape?.isForm == true
        if (form) form(theme!!.shape, state, radius, color.copy(alpha = light), palette, metal, motion) else ticks(state, look.personality, radius, color.copy(alpha = light), motion, idle && around.playing)
        if (theme == null) arcs(state, look.personality, radius, motion) else {
            if (!form) shape(theme.shape, radius, metal, motion.turn * 360f, state == CoreState.ERROR)
            particles(if (look.festive != null) maxOf(theme.particles, look.sparks) else theme.particles, radius, motion.beat, palette.soft)
            look.festive?.let { ornaments(it, radius, motion.beat, color, metal) }
        }
        if (state == CoreState.SPEAKING && !form) ripples(radius, motion.beat, palette.soft)
        if (idle && around.charging) charge(radius, motion.beat, palette.soft)
        if (motion.flare > 0) drawCircle(palette.soft.copy(alpha = 0.6f * motion.flare), radius * (0.4f + 0.55f * (1 - motion.flare)), style = Stroke(radius * 0.02f))
        if (!form) translate(tilt.x * radius * 0.12f, tilt.y * radius * 0.12f) {
            ember(state, radius, color, palette.deep, motion, if (alive) 0.8f else 1f)
            if (alive) MindSphere.draw(this, radius, if (state == CoreState.ERROR) color else palette.soft, metal, light, motion)
        }
        if (look.tilt) {
            // The light stands still while the core turns under it.
            val shine = center + Offset(-tilt.x * radius * 0.45f, -tilt.y * radius * 0.45f - radius * 0.15f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f * light), Color.Transparent), shine, radius * 0.5f), radius * 0.5f, shine)
        }
        if (mood.feeling != null) feel(mood, radius, motion.beat, color, metal)
        if (motion.party > 0) sparks(radius, 1 - motion.party, palette.bright, palette.soft)
    }
    ChargeFill(Modifier.size(size))
    TimerRingsOver(size)
    }
}

private fun DrawScope.glow(radius: Float, color: Color, alpha: Float) = drawCircle(
    Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius),
    radius,
)

private fun DrawScope.ticks(state: CoreState, who: Personality, radius: Float, color: Color, motion: Motion, music: Boolean) {
    val count = if (who == Personality.VILLAIN) 36 else 48
    repeat(count) { i ->
        val angle = 2 * PI * i / count
        val wave = abs(sin(angle * 3 + motion.turn * 2 * PI)).toFloat()
        val rest = when {
            // Long and short spikes, like a dark crown.
            who == Personality.VILLAIN -> if (i % 3 == 0) 0.11f else 0.03f
            music -> 0.03f + 0.05f * abs(sin(angle * 2 + motion.beat * 6 * PI)).toFloat()
            else -> 0.04f
        }
        val length = radius * when (state) {
            CoreState.LISTENING -> rest + 0.05f * wave * motion.pulse + 0.15f * wave * motion.level
            CoreState.SPEAKING -> rest + 0.07f * motion.level
            CoreState.THINKING -> if ((i / count.toFloat() - motion.turn).mod(1f) > 0.75f) 0.12f else 0.03f
            else -> rest
        }
        val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val start = radius * 0.77f
        drawLine(
            color.copy(alpha = 0.75f * color.alpha),
            center + direction * start,
            center + direction * (start + length),
            strokeWidth = radius * 0.014f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.arcs(state: CoreState, who: Personality, radius: Float, motion: Motion) {
    // The broken ring makes the error state recognisable without relying on colour.
    val broken = state == CoreState.ERROR
    val angle = when (who) {
        Personality.SERIOUS -> motion.turn * 360f
        // Looks one way, changes its mind, and goes back.
        Personality.SARCASTIC -> 55f * sin(motion.turn * 2 * PI).toFloat() - 12f
        Personality.VILLAIN -> -motion.turn * 360f
    }
    ring(radius * 0.64f, radius * 0.055f, if (broken) 42f else if (who == Personality.SARCASTIC) 80f else 98f, angle)
    if (who == Personality.VILLAIN) ring(radius * 0.52f, radius * 0.022f, if (broken) 20f else 60f, motion.turn * 720f)
}

private fun DrawScope.ring(ring: Float, width: Float, sweep: Float, angle: Float) = rotate(angle) {
    repeat(3) { i ->
        drawArc(
            UltronColors.Silver,
            startAngle = i * 120f - 90f,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = center - Offset(ring, ring),
            size = Size(ring * 2, ring * 2),
            style = Stroke(width, cap = StrokeCap.Round),
        )
    }
}

/** A celebration: silver and red sparks fly out of the core, slow down and fade. */
internal fun DrawScope.sparks(radius: Float, progress: Float, red: Color, soft: Color) = repeat(42) { i ->
    val angle = 2 * PI * (i * 0.618034)
    val far = 0.35f + 0.6f * ((i * 37) % 100) / 100f
    val way = 1 - (1 - progress) * (1 - progress)
    val at = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (radius * far * way) + Offset(0f, radius * 0.12f * progress * progress)
    val color = when (i % 3) { 0 -> UltronColors.Silver; 1 -> red; else -> soft }
    drawCircle(color.copy(alpha = (1 - progress).coerceIn(0f, 1f)), radius * (0.012f + 0.012f * (i % 3)), at)
}

private fun DrawScope.ripples(radius: Float, turn: Float, color: Color) = repeat(3) { i ->
    val progress = (turn * 12 + i / 3f).mod(1f)
    drawCircle(
        color.copy(alpha = 0.7f * (1 - progress)),
        radius * (0.36f + 0.22f * progress),
        style = Stroke(radius * 0.018f),
    )
}

/** A slow ring that fills, while the phone charges. */
private fun DrawScope.charge(radius: Float, beat: Float, color: Color) {
    val progress = (beat * 3).mod(1f)
    drawCircle(color.copy(alpha = 0.35f * (1 - progress)), radius * (0.95f - 0.5f * (1 - progress)), style = Stroke(radius * 0.012f))
}

private fun DrawScope.ember(state: CoreState, radius: Float, color: Color, deep: Color, motion: Motion, scale: Float = 1f) {
    val strength = if (state == CoreState.IDLE) 0.03f else 0.05f
    val size = scale * radius * (0.35f + strength * motion.pulse + 0.1f * motion.level)
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFFFFE9E4),
            0.35f to color,
            1f to deep,
            center = center,
            radius = size,
        ),
        size,
    )
}

/** The core without a screen around it, for stickers. Always in Ultron's own colors. */
internal fun DrawScope.portrait(state: CoreState, mood: Mood, form: CoreShape?, motion: Motion, radius: Float) {
    val palette = Personality.SERIOUS.palette
    val color = if (state == CoreState.ERROR) UltronColors.Amber else mood.tint(palette.bright)
    // A dark plate, because a chat may be white.
    drawCircle(Color(0xF2140B0D), radius)
    drawCircle(UltronColors.Silver.copy(alpha = 0.55f), radius * 0.985f, style = Stroke(radius * 0.02f))
    glow(radius * 0.97f, color, 0.4f + 0.25f * motion.pulse)
    val inside = radius * 0.92f
    if (form != null) form(form, state, inside, color, palette, UltronColors.Silver, motion) else {
        ticks(state, Personality.SERIOUS, inside, color, motion, false)
        arcs(state, Personality.SERIOUS, inside, motion)
        if (state == CoreState.SPEAKING) ripples(inside, motion.beat, palette.soft)
        ember(state, inside, color, palette.deep, motion)
    }
    if (mood.feeling != null) feel(mood, inside, motion.beat, color, UltronColors.Silver)
    if (motion.party > 0) sparks(radius * 1.15f, 1 - motion.party, palette.bright, palette.soft)
}
