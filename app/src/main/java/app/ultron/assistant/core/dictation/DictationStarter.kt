package app.ultron.assistant.core.dictation

import android.accessibilityservice.AccessibilityService
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.di.MainScope
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Starts dictation from a command, the tile or the floating button. */
@Singleton
class DictationStarter @Inject constructor(
    private val dictation: Dictation,
    private val screen: ScreenControl,
    // The engine runs the actions, and one of them needs this class.
    private val engine: Lazy<ChatEngine>,
    @param:MainScope private val scope: CoroutineScope,
) {
    /** Ultron finishes his answer first, or he would dictate himself. */
    fun startWhenQuiet() {
        scope.launch {
            delay(300)
            withTimeoutOrNull(5_000) {
                combine(engine.get().state, engine.get().speaking) { state, speaking -> !state.listening && !state.thinking && !speaking }.first { it }
            }
            dictation.start()
        }
    }

    fun startFromPanel() {
        scope.launch {
            screen.global(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            delay(500) // The text field is reachable again once the panel is gone.
            dictation.start()
        }
    }

    fun stop() = dictation.close()
}

/** The tile in the quick settings panel. */
@AndroidEntryPoint
class DictationTile : TileService() {
    @Inject lateinit var starter: DictationStarter
    @Inject lateinit var screen: ScreenControl

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (screen.ready) return starter.startFromPanel()
        // Without screen control there is nothing to write with. The app explains how to turn it on.
        val open = Intent(this, UltronActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 3, open, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(open)
        }
    }
}
