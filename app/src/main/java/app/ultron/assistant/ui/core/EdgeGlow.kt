package app.ultron.assistant.ui.core

import android.content.Context
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.helper.Surroundings
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.VoiceLevel
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.palette
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Soft light along the edges. Only a picture: every touch goes through it. */
@Composable
fun GlowingEdges(speaking: Boolean, modifier: Modifier = Modifier) {
    val color = LocalLook.current.palette.bright
    val motion = rememberMotion(if (speaking) CoreState.SPEAKING else CoreState.LISTENING, true, 1f) { if (speaking) VoiceLevel.ultron() else VoiceLevel.user() }
    Canvas(modifier.fillMaxSize()) {
        motion.frame
        val deep = 22.dp.toPx() * (0.7f + 0.3f * motion.pulse + 0.8f * motion.level)
        val light = color.copy(alpha = (0.35f + 0.15f * motion.pulse + 0.35f * motion.level).coerceAtMost(0.8f))
        val colors = listOf(light, Color.Transparent); val back = listOf(Color.Transparent, light)
        drawRect(Brush.horizontalGradient(colors, 0f, deep), size = Size(deep, size.height))
        drawRect(Brush.horizontalGradient(back, size.width - deep, size.width), Offset(size.width - deep, 0f), Size(deep, size.height))
        drawRect(Brush.verticalGradient(colors, 0f, deep), size = Size(size.width, deep))
        drawRect(Brush.verticalGradient(back, size.height - deep, size.height), Offset(0f, size.height - deep), Size(size.width, deep))
    }
}

/** The light in Ultron's own windows. */
@Composable
fun GlowHere(engine: ChatEngine) {
    if (!LocalLook.current.glow) return
    val state by engine.state.collectAsStateWithLifecycle()
    val speaking by engine.speaking.collectAsStateWithLifecycle()
    if (state.listening || speaking) GlowingEdges(speaking = !state.listening)
}

/** The same light above other apps, while Ultron listens or speaks. It does not touch the edge lighting of the phone, which has its own window. */
@Singleton
class EdgeGlow @Inject constructor(
    @param:ApplicationContext private val context: Context, private val control: ScreenControl, private val settings: SettingsStore, private val engine: Lazy<ChatEngine>,
    private val screen: Screen, private val around: Surroundings, private val device: DeviceState, private val profiles: Profiles, @param:MainScope private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var window: Overlay? = null
    private var shown: Boolean? = null

    fun attach(service: UltronAccessibilityService) {
        detach()
        job = scope.launch {
            combine(settings.settings, engine.get().state, engine.get().speaking) { set, state, speaking -> if (!set.edgeGlow || profiles.kids) null else if (state.listening) false else if (speaking) true else null }.distinctUntilChanged().collectLatest { speaking ->
                if (speaking == null) return@collectLatest hide()
                look(service, speaking)
                control.changes.collectLatest { look(service, speaking) }
            }
        }
    }
    fun detach() { job?.cancel(); job = null; hide() }

    private suspend fun look(service: UltronAccessibilityService, speaking: Boolean) = if (withContext(Dispatchers.Default) { may() }) show(service, speaking) else hide()

    private suspend fun may(): Boolean {
        if (!around.awake || device.isLocked() || !Settings.canDrawOverlays(context)) return false
        val view = screen.whole() ?: return false
        return !OfferRules.isPrivate(view, context.packageName, settings.current().helperSkipped) && !around.busy(view.app)
    }

    private fun show(service: UltronAccessibilityService, speaking: Boolean) {
        if (window != null && shown == speaking) return
        hide(); shown = speaking
        window = Overlay(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Gravity.CENTER, wholeScreen = true, keepAwake = false) { GlowingEdges(speaking) }
    }
    private fun hide() { window?.close(); window = null; shown = null }
}
