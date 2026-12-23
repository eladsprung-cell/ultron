package app.ultron.assistant.ui.nav

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.palette

/** Moves between Ultron's screens. All of it is over in less than 400 milliseconds. */
internal object Cinema {
    private const val IN = 300
    private const val OUT = 160
    fun enter(forward: Boolean): EnterTransition = fadeIn(tween(IN, 40)) + scaleIn(tween(IN + 40, easing = FastOutSlowInEasing), if (forward) 0.92f else 1.06f)
    fun exit(forward: Boolean): ExitTransition = fadeOut(tween(OUT)) + scaleOut(tween(OUT), if (forward) 1.05f else 0.95f)
    /** Not with TalkBack, and not when animations are removed in Android. */
    fun allowed(context: Context) = ValueAnimator.areAnimatorsEnabled() && !context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
}

/** A ring of the core's light runs ahead of the new screen. It takes no touches and says nothing. */
@Composable
internal fun LeadingGlow(route: String?, on: Boolean, modifier: Modifier = Modifier) {
    val far = remember { Animatable(1f) }
    val first = remember { arrayOf(route) }
    val palette = LocalLook.current.palette
    LaunchedEffect(route) {
        val changed = first[0] != null && first[0] != route
        first[0] = route
        if (on && changed) { far.snapTo(0f); far.animateTo(1f, tween(360, easing = FastOutSlowInEasing)) }
    }
    Canvas(modifier) {
        val at = far.value
        if (at >= 1f) return@Canvas
        val radius = size.maxDimension * (0.08f + 0.6f * at)
        val middle = Offset(size.width / 2, size.height / 2)
        drawCircle(Brush.radialGradient(listOf(palette.bright.copy(alpha = 0.28f * (1 - at)), Color.Transparent), middle, radius), radius, middle)
        drawCircle(palette.soft.copy(alpha = 0.55f * (1 - at)), radius * 0.8f, middle, style = Stroke(size.minDimension * 0.008f))
    }
}
