package app.ultron.assistant.ui.wake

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
        if (savedInstanceState == null) begin(intent)
        enableEdgeToEdge()
        setContent {
            UltronTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.Center) {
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
        const val LISTEN = "listen"
        const val TYPE = "type"
        fun intent(context: Context, start: String) = Intent(context, WakeActivity::class.java).setAction(start).putExtra(START, start).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
