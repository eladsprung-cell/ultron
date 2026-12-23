package app.ultron.assistant.ui.quick

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.handy.Party
import app.ultron.assistant.core.handy.QuietTimes
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Ultron's own sounds. They were made for him by tools/sounds/make.py. */
enum class UltronSound(val file: Int, val on: (UltronSettings) -> Boolean) {
    WAKE(R.raw.wake, { it.wakeSound }),
    LISTEN(R.raw.sound_listen, { it.sounds && it.soundListen }),
    THINK(R.raw.sound_think, { it.sounds && it.soundThink }),
    DONE(R.raw.sound_done, { it.sounds && it.soundDone }),
    ERROR(R.raw.sound_error, { it.sounds && it.soundError }),
    PARTY(R.raw.sound_party, { it.sounds && it.celebrations }),
}

/** Plays them, but not on silent or vibrate, in Do Not Disturb, in quiet hours, in Shabbat mode or during a call. */
@Singleton
class Sounds @Inject constructor(
    @param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val quiet: QuietTimes, private val engine: ChatEngine, private val speaker: Speaker, @param:MainScope private val scope: CoroutineScope,
) {
    private val pool by lazy {
        SoundPool.Builder().setMaxStreams(2).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    }
    private val loaded by lazy { UltronSound.entries.associateWith { pool.load(context, it.file, 1) } }
    private var woke = 0L
    private var waiting: Job? = null
    /** For tests. */
    internal var heard: (UltronSound) -> Unit = {}

    /** Loads them early, so the first one is not late. */
    fun prepare() { loaded }

    fun begin() {
        scope.launch { Party.count.drop(1).collect { play(UltronSound.PARTY) } }
        scope.launch {
            var before = ChatState()
            engine.state.collect { now -> changed(before, now); before = now }
        }
    }

    private fun changed(before: ChatState, now: ChatState) {
        // The wake word has its own sound a moment earlier.
        if (now.listening && !before.listening && System.nanoTime() - woke > 2_000_000_000) scope.launch { play(UltronSound.LISTEN) }
        if (now.thinking && !before.thinking) {
            waiting?.cancel()
            // A quick answer needs no sound in between.
            waiting = scope.launch { delay(900); if (engine.state.value.thinking) play(UltronSound.THINK) }
        }
        if (before.working && !now.working && !now.listening && now.question == null) scope.launch {
            waiting?.cancel()
            if (now.failed) play(UltronSound.ERROR) else { delay(150); if (!speaker.speaking.value && now.reply != null) play(UltronSound.DONE) }
        }
    }

    fun wake() { woke = System.nanoTime(); scope.launch { play(UltronSound.WAKE) } }

    suspend fun play(sound: UltronSound) {
        if (!sound.on(settings.current()) || context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL || quiet.now()) return
        heard(sound)
        pool.play(loaded.getValue(sound), 0.6f, 0.6f, 1, 0, 1f)
    }

    /** For the button next to each switch. The user asked to hear it, so only the phone's own volume counts. */
    fun sample(sound: UltronSound) { pool.play(loaded.getValue(sound), 0.6f, 0.6f, 1, 0, 1f) }
}
