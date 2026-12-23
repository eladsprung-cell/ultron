package app.ultron.assistant.ui.ring

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.RingService
import app.ultron.assistant.core.schedule.RingState
import app.ultron.assistant.core.schedule.Ringing
import app.ultron.assistant.core.schedule.title
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Covers the lock screen while something rings. It shows nothing private before the first unlock. */
@AndroidEntryPoint
class RingActivity : AppCompatActivity() {
    @Inject lateinit var ringing: Ringing

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Before the first unlock the settings cannot be read, so the theme must not touch them.
        val unlocked = getSystemService(android.os.UserManager::class.java).isUserUnlocked
        setContent {
            val body: @androidx.compose.runtime.Composable () -> Unit = {
                val state by ringing.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.active) { if (!state.active) finish() }
                RingScreen(
                    title = if (state.findPhone) stringResource(R.string.ring_find) else state.items.joinToString("\n") { it.title(this) },
                    state = state,
                    stop = { RingService.stop(this) },
                    more = { minutes -> RingService.snooze(this, minutes) },
                )
            }
            if (unlocked) UltronTheme(body) else UltronTheme(app.ultron.assistant.ui.theme.Look(living = false), body)
        }
    }
}

@Composable
private fun RingScreen(title: String, state: RingState, stop: () -> Unit, more: (Long) -> Unit) = Surface(Modifier.fillMaxSize()) {
    Column(
        Modifier.safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(LocalTime.now().format(DateTimeFormatter.ofPattern("H:mm")), style = MaterialTheme.typography.displayLarge)
        UltronCore(CoreState.SPEAKING)
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        val item = state.items.lastOrNull()
        if (item != null) {
            val isTimer = item.kind == Kind.TIMER
            OutlinedButton({ more(if (isTimer) 1 else RingService.SNOOZE_MINUTES) }, Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Text(stringResource(if (isTimer) R.string.ring_minute else R.string.ring_snooze), style = MaterialTheme.typography.titleMedium)
            }
        }
        BigButton(R.string.ring_stop, onClick = stop)
    }
}
