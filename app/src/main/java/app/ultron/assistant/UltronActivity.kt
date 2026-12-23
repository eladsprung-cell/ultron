package app.ultron.assistant

import app.ultron.assistant.ui.profile.KidsScreen
import app.ultron.assistant.core.routine.AndroidRoutineHardware
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.chat.ChatEngine
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import app.ultron.assistant.core.settings.Setup
import app.ultron.assistant.ui.setup.SetupScreen
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.Speed
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.ui.nav.SettingsRoute
import app.ultron.assistant.ui.nav.UltronRoot
import app.ultron.assistant.ui.core.touchSparks
import app.ultron.assistant.ui.theme.Look
import app.ultron.assistant.ui.theme.palette
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/** AppCompatActivity is required for switching the language inside the app. */
@AndroidEntryPoint
class UltronActivity : AppCompatActivity() {
    @Inject lateinit var navigator: Navigator

    @Inject lateinit var wake: Wake
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var profiles: Profiles
    @Inject lateinit var rules: app.ultron.assistant.core.routine.IfThens
    @Inject lateinit var engine: ChatEngine
    @Inject lateinit var setup: Setup
    @Inject lateinit var replies: app.ultron.assistant.core.messages.Replies

    private val show = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** The app is on the screen, so this is a moment when Android allows the microphone to start. */
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { profiles.appOpened() }
        lifecycleScope.launch { if (settings.current().wakeOn) wake.start() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        // Only for a start from the app's own icon. A notification or a widget wants its screen at once.
        if (savedInstanceState == null && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) lifecycleScope.launch { show.value = settings.current().bootShow && !profiles.kids && !setup.open.value }
        setContent {
            UltronTheme {
                val night = app.ultron.assistant.ui.theme.LocalLook.current.night
                androidx.compose.runtime.LaunchedEffect(night) { dim(night) }
                val people by profiles.state.collectAsStateWithLifecycle()
                val setupOpen by setup.open.collectAsStateWithLifecycle()
                val look = app.ultron.assistant.ui.theme.LocalLook.current
                val palette = app.ultron.assistant.ui.theme.LocalLook.current.palette
                if (people.kids) UltronTheme(Look(living = false)) { KidsScreen() } else if (setupOpen) SetupScreen(setup::finish) else androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.touchSparks(look.touch && !night, palette.bright, palette.soft)) { UltronRoot(navigator.wanted, onShown = { navigator.wanted.value = null }) }
                app.ultron.assistant.ui.core.GlowHere(engine)
                if (show.collectAsStateWithLifecycle().value) app.ultron.assistant.ui.core.BootShow { show.value = false }
            }
        }
        if (savedInstanceState == null) {
            measureStart()
            propose(intent)
        }
    }

    /** Only inside Ultron, and never brighter than the phone is now. */
    private fun dim(night: Boolean) {
        val now = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 255) / 255f
        window.attributes = window.attributes.apply { screenBrightness = if (night && now > NIGHT_LIGHT) NIGHT_LIGHT else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    /** From the moment Android started the app until its first picture. Only when the app was not already running. */
    private fun measureStart() {
        val began = android.os.Process.getStartUptimeMillis()
        if (measured || android.os.SystemClock.uptimeMillis() - began > 10_000) return
        measured = true
        window.decorView.post { Speed.note(Speed.Kind.START, android.os.SystemClock.uptimeMillis() - began) }
    }

    companion object {
        /** Opens the part of the settings that keeps the wake word on. */
        const val EXTRA_ALWAYS_ON = "ultron_always_on"
        /** One of Ultron's own screens, from a widget. */
        const val EXTRA_OPEN = "ultron_open"
        private const val NIGHT_LIGHT = 0.12f
        private var measured = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        propose(intent)
    }

    /** The user tapped the notification of a routine that waits for a yes. */
    private fun propose(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_ALWAYS_ON, false)) navigator.open(SettingsRoute.WAKE)
        intent.getStringExtra(EXTRA_OPEN)?.let { intent.removeExtra(EXTRA_OPEN); if (it.startsWith("answer/")) { it.split('/').drop(1).mapNotNull(String::toIntOrNull).let { at -> if (at.size == 2 && replies.take(at[0], at[1])) navigator.open("messages") } } else if (it.startsWith("how/")) { navigator.open("chat"); it.removePrefix("how/").toLongOrNull()?.let(engine::askHow) } else navigator.open(it) }
        val command = intent.getStringExtra(AndroidRoutineHardware.EXTRA_ASK) ?: return
        intent.removeExtra(AndroidRoutineHardware.EXTRA_ASK)
        // This activity is exported. Only Ultron's own routine notification knows the token.
        val token = intent.getStringExtra(AndroidRoutineHardware.EXTRA_TOKEN)
        intent.removeExtra(AndroidRoutineHardware.EXTRA_TOKEN)
        if (token == null || token != AndroidRoutineHardware.token(this)) return
        if (command.startsWith(app.ultron.assistant.core.routine.IfThens.SEND)) { command.removePrefix(app.ultron.assistant.core.routine.IfThens.SEND).toLongOrNull()?.let { rules.sendNow(it) }; return }
        engine.open(null)
        navigator.open("chat")
        engine.propose(command)
    }
}
