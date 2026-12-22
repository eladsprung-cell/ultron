package app.ultron.assistant

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.ui.nav.UltronRoot
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/** AppCompatActivity is required for switching the language inside the app. */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var navigator: Navigator

    @Inject lateinit var wake: Wake
    @Inject lateinit var settings: SettingsStore

    /** The app is on the screen, so this is a moment when Android allows the microphone to start. */
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { if (settings.current().wakeOn) wake.start() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        setContent { UltronTheme { UltronRoot(navigator.wanted, onShown = { navigator.wanted.value = null }) } }
    }
}
