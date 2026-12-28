package app.ultron.assistant.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.wake.AudioFeed
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.core.wake.WakeEvents
import app.ultron.assistant.core.wake.WakeListener
import app.ultron.assistant.core.wake.WakePhrase
import app.ultron.assistant.core.wake.WakePhrases
import app.ultron.assistant.core.wake.WakeReceiver
import app.ultron.assistant.core.wake.isDefaultAssistant
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The highest score of the last moment for each phrase, and how often each one woke during the test. */
data class WakeTest(val running: Boolean = false, val scores: Map<String, Float> = emptyMap(), val woke: Map<String, Int> = emptyMap(), val noMicrophone: Boolean = false)

@HiltViewModel
class WakeViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: SettingsStore,
    private val permissions: PermissionManager,
    private val phrases: WakePhrases,
    private val listener: WakeListener,
    val wake: Wake,
) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UltronSettings())
    val all = phrases.all
    val test = MutableStateFlow(WakeTest())
    /** True after a file that is not a wake word model was picked. */
    val badFile = MutableStateFlow(false)
    private var testJob: Job? = null

    fun missing() = listOf(AppPermission.MICROPHONE, AppPermission.NOTIFICATIONS, AppPermission.OVERLAY, AppPermission.BATTERY, AppPermission.FULL_SCREEN)
        .filterNot(permissions::isGranted)

    /** Ultron may listen without a notification: as the assistant, or through the accessibility service. */
    fun isAssistant() = isDefaultAssistant(context) || wake.alwaysOn

    fun change(change: (UltronSettings) -> UltronSettings) { viewModelScope.launch { store.update(change) } }

    fun switch(on: Boolean) {
        change { it.copy(wakeOn = on) }
        if (on) {
            wake.start()
            WakeReceiver.schedule(context)
        } else {
            wake.stop()
            WakeReceiver.cancel(context)
        }
    }

    fun select(phrase: WakePhrase, on: Boolean) = change { now ->
        val chosen = if (on) now.wakePhrases + phrase.id else now.wakePhrases - phrase.id
        // With nothing chosen it would listen for nothing. The main switch is for that.
        if (chosen.isEmpty()) now else now.copy(wakePhrases = chosen)
    }

    fun import(file: Uri) = viewModelScope.launch {
        val added = phrases.add(file)
        badFile.value = added == null
        if (added != null) select(added, true)
    }

    fun delete(phrase: WakePhrase) {
        change { now -> now.copy(wakePhrases = (now.wakePhrases - phrase.id).ifEmpty { UltronSettings().wakePhrases }) }
        phrases.delete(phrase)
    }

    fun toggleTest() {
        if (testJob?.isActive == true) {
            testJob?.cancel()
            return
        }
        testJob = viewModelScope.launch {
            test.value = WakeTest(running = true)
            wake.testing.value = true
            try {
                delay(400) // The service needs a moment to let go of the microphone.
                val now = store.current()
                val opened = listener.listen(now.wakePhrases, now.wakeSensitivity, object : WakeEvents {
                    override fun onScores(scores: Map<WakePhrase, Float>) = test.update { old ->
                        old.copy(scores = scores.entries.associate { (phrase, score) -> phrase.id to maxOf(score, (old.scores[phrase.id] ?: 0f) - 0.04f) })
                    }

                    override fun onWake(phrase: WakePhrase, feed: AudioFeed) {
                        feed.close()
                        test.update { it.copy(woke = it.woke + (phrase.id to (it.woke[phrase.id] ?: 0) + 1)) }
                    }
                }, now.ownWake)
                if (!opened) test.update { it.copy(noMicrophone = true) }
            } finally {
                wake.testing.value = false
                test.update { it.copy(running = false, scores = emptyMap()) }
            }
        }
    }

    override fun onCleared() { wake.testing.value = false }
}
