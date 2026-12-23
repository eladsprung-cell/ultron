package app.ultron.assistant.ui.wake

import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** The same window for the lock screen, and for phones where Ultron may not appear above other apps. */
@AndroidEntryPoint
class WakeActivity : AppCompatActivity() {
    @Inject lateinit var engine: ChatEngine
    @Inject lateinit var wakeWindow: WakeWindow

    private var typing by mutableStateOf(false)
    /** The boot-up show, over a window that already listens. */
    private var show by mutableStateOf(false)
    @Inject lateinit var settings: app.ultron.assistant.core.settings.SettingsStore

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        begin(intent)
    }

    /** A widget, the tile or the lock screen notification can start a conversation here. */
    private fun begin(intent: Intent) {
        when (intent.getStringExtra(START)) {
            LISTEN -> engine.listen()
            TYPE -> typing = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) { begin(intent); if (intent.getBooleanExtra(SHOW, false)) lifecycleScope.launch { show = settings.current().bootShow } }
        enableEdgeToEdge()
        setContent {
            UltronTheme {
                app.ultron.assistant.ui.core.GlowHere(engine)
                Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.Center) {
                    if (show) return@Box app.ultron.assistant.ui.core.BootShow { show = false }
                    if (typing) TypeCard({ typing = false; engine.send(it) }) { finish() } else WakeCard(engine) {
                        wakeWindow.close()
                        finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val START = "start"
        const val SHOW = "show"
        const val LISTEN = "listen"
        const val TYPE = "type"
        fun intent(context: Context, start: String) = Intent(context, WakeActivity::class.java).setAction(start).putExtra(START, start).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
