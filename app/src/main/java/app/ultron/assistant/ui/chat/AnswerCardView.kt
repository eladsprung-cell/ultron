package app.ultron.assistant.ui.chat

import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.AnswerCard
import app.ultron.assistant.core.chat.CardKind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.clockText
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.UltronColors
import app.ultron.assistant.ui.theme.palette
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The card under an answer. A tap opens the right place. It stands still when animations are removed in Android. */
@Composable
internal fun AnswerCardView(card: AnswerCard, timers: List<Scheduled>, open: (String) -> Unit) {
    val context = LocalContext.current
    val moves = remember { ValueAnimator.areAnimatorsEnabled() }
    val label = stringResource(
        when (card.kind) {
            CardKind.TIMER -> R.string.card_timers
            CardKind.EVENT -> R.string.card_calendar
            CardKind.ROUTINE -> R.string.card_routines
            CardKind.COUNTDOWN -> R.string.card_days
            else -> R.string.card_info
        },
    )
    // The ring belongs to the real timer, so a cancelled one never seems to go on.
    val timer = if (card.kind == CardKind.TIMER) card.at?.toMillis()?.let { end -> timers.filter { "${it.seconds}" == card.value }.minByOrNull { kotlin.math.abs(it.at - end) } } else null
    var left by remember { mutableLongStateOf(0L) }
    if (timer != null) LaunchedEffect(timer) { do { left = timer.pausedMillis ?: (timer.at - System.currentTimeMillis()).coerceAtLeast(0); delay(1_000) } while (left > 0 && timer.pausedMillis == null) }
    Surface(
        onClick = {
            when (card.kind) {
                CardKind.TIMER -> open("lists")
                CardKind.EVENT -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/${card.at?.toMillis() ?: System.currentTimeMillis()}"))) }
                CardKind.ROUTINE -> open("settings/routines")
                CardKind.COUNTDOWN -> open("settings/extras")
                else -> open("settings/info")
            }
        },
        modifier = Modifier.padding(top = 6.dp), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Picture(card, if (timer != null && timer.seconds > 0) (left / (timer.seconds * 1_000f)).coerceIn(0f, 1f) else 0f, moves)
            val value = when (card.kind) {
                CardKind.TIMER -> if (timer == null) stringResource(R.string.card_over) else clockText(left)
                CardKind.EVENT, CardKind.COUNTDOWN -> ""
                // The mark keeps the minus on the left of the number in Hebrew too.
                else -> if (card.value.startsWith("-")) "\u200E${card.value}" else card.value
            }
            val name = @Composable { Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // A rate is a whole sentence, so the label goes below it.
            if (card.kind == CardKind.RATE) Column(Modifier.weight(1f, fill = false)) { Text(value, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)); name() }
            else { if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content)); name() }
        }
    }
}

@Composable
private fun Picture(card: AnswerCard, part: Float, moves: Boolean) {
    val now: State<Float> = if (moves && card.kind != CardKind.TIMER) rememberInfiniteTransition(label = "card").animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing), RepeatMode.Restart), label = "card") else remember { mutableFloatStateOf(0.35f) }
    val measurer = rememberTextMeasurer()
    val red = LocalLook.current.palette.bright
    Canvas(Modifier.size(56.dp)) {
        when (card.kind) {
            CardKind.SUN -> sun(now.value, center, size.minDimension * 0.22f)
            CardKind.CLOUDS -> cloud(now.value)
            CardKind.RAIN, CardKind.STORM, CardKind.SNOW -> { drops(now.value, card.kind == CardKind.SNOW); cloud(0f); if (card.kind == CardKind.STORM && now.value % 0.5f < 0.12f) bolt() }
            CardKind.TIMER -> { ring(1f, UltronColors.DimSilver.copy(alpha = 0.3f)); ring(part, red) }
            CardKind.RATE -> {
                val wide = kotlin.math.abs(cos(now.value * 2 * Math.PI)).toFloat().coerceAtLeast(0.12f) * size.width * 0.38f
                drawOval(UltronColors.Amber, Offset(center.x - wide, size.height * 0.12f), Size(wide * 2, size.height * 0.76f), style = Stroke(size.width * 0.07f))
            }
            CardKind.ROUTINE -> repeat(3) { row ->
                val y = size.height * (0.25f + row * 0.25f)
                drawCircle(if (now.value * 4 > row) red else UltronColors.DimSilver, size.width * 0.06f, Offset(size.width * 0.2f, y))
                drawLine(UltronColors.Silver, Offset(size.width * 0.36f, y), Offset(size.width * 0.86f, y), size.width * 0.05f, StrokeCap.Round)
            }
            CardKind.EVENT, CardKind.COUNTDOWN -> {
                val round = CornerRadius(size.width * 0.12f)
                drawRoundRect(UltronColors.Silver, Offset(size.width * 0.1f, size.height * 0.1f), Size(size.width * 0.8f, size.height * 0.8f), round)
                drawRoundRect(red, Offset(size.width * 0.1f, size.height * 0.1f), Size(size.width * 0.8f, size.height * 0.22f), round)
                // A page that turns at the top now and then.
                val fold = ((now.value - 0.7f) / 0.3f).coerceIn(0f, 1f)
                if (fold > 0) drawRoundRect(Color.White.copy(alpha = 1 - fold), Offset(size.width * 0.1f, size.height * 0.32f), Size(size.width * 0.8f, size.height * 0.58f * (1 - fold)), round)
                val day = measurer.measure(card.value, TextStyle(color = UltronColors.NearBlack, fontSize = (size.height * (if (card.value.length > 2) 0.28f else 0.4f)).toSp()))
                drawText(day, topLeft = Offset(center.x - day.size.width / 2f, size.height * 0.61f - day.size.height / 2f))
            }
        }
    }
}

private fun DrawScope.ring(part: Float, color: Color) = drawArc(color, -90f, 360f * part, false, Offset(size.width * 0.1f, size.height * 0.1f), Size(size.width * 0.8f, size.height * 0.8f), style = Stroke(size.width * 0.09f, cap = StrokeCap.Round))

private fun DrawScope.sun(now: Float, at: Offset, radius: Float) {
    drawCircle(UltronColors.Amber, radius, at)
    repeat(8) {
        val angle = (it / 8f + now / 8f) * 2 * Math.PI
        fun point(far: Float) = Offset(at.x + (cos(angle) * radius * far).toFloat(), at.y + (sin(angle) * radius * far).toFloat())
        drawLine(UltronColors.Amber, point(1.35f), point(1.8f), radius * 0.2f, StrokeCap.Round)
    }
}

private fun DrawScope.cloud(now: Float) {
    val slide = sin(now * 2 * Math.PI).toFloat() * size.width * 0.05f
    listOf(Triple(0.32f, 0.44f, 0.16f), Triple(0.52f, 0.34f, 0.2f), Triple(0.7f, 0.46f, 0.15f)).forEach { (x, y, r) -> drawCircle(UltronColors.Silver, size.width * r, Offset(size.width * x + slide, size.height * y)) }
    drawRoundRect(UltronColors.Silver, Offset(size.width * 0.18f + slide, size.height * 0.42f), Size(size.width * 0.66f, size.height * 0.19f), CornerRadius(size.width * 0.1f))
}

private fun DrawScope.drops(now: Float, snow: Boolean) = repeat(6) {
    val x = size.width * (0.24f + it * 0.105f)
    val y = size.height * (0.6f + (now * (if (snow) 1 else 2) + it * 0.37f) % 1f * 0.36f)
    if (snow) drawCircle(Color.White, size.width * 0.028f, Offset(x, y)) else drawLine(Color(0xFF8FB8D8), Offset(x, y), Offset(x - size.width * 0.02f, y + size.height * 0.08f), size.width * 0.03f, StrokeCap.Round)
}

private fun DrawScope.bolt() {
    val points = listOf(0.54f to 0.56f, 0.44f to 0.76f, 0.54f to 0.76f, 0.46f to 0.96f).map { (x, y) -> Offset(size.width * x, size.height * y) }
    points.zipWithNext { a, b -> drawLine(UltronColors.Amber, a, b, size.width * 0.05f, StrokeCap.Round) }
}
