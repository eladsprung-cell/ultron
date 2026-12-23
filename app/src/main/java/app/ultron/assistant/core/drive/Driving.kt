package app.ultron.assistant.core.drive

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.friends.FriendHardware
import app.ultron.assistant.core.handy.ShabbatMode
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.IncomingMessages
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.LockedReading
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Whether driving mode is on. By itself, so that the registry can ask without knowing anything else. */
@Singleton
class DrivingState @Inject constructor() {
    val on = MutableStateFlow(false)

    /** Everything that taps, types, or needs eyes on the phone. */
    fun blocks(id: String) = on.value && LOOKING.matches(id)

    private companion object {
        val LOOKING = Regex("app_task|phone_switch|setting_find|screen_.*|scroll|numbers_show|taught_run|teach_start|voice_note_send|send_text|dictation_start|own_app_(?:start|play|search)|game_.*|games_open|look_open|helper_(?:open|resume)|ability_create|shortcut_create")
    }
}

/** Driving mode: messages from chosen people are read aloud, and nothing touches the screen. */
@Singleton
class Driving @Inject constructor(
    @ApplicationContext context: Context, private val state: DrivingState, private val alerts: Alerts, private val settings: SettingsStore, private val speaker: Speaker, private val texts: SpokenTexts,
    private val device: DeviceState, private val hardware: FriendHardware, private val profiles: Profiles, private val shabbat: ShabbatMode, private val now: Now, @param:MainScope private val scope: CoroutineScope,
) {
    private val file = context.getSharedPreferences("driving", Context.MODE_PRIVATE)
    private var reading: Job? = null
    private val read = LinkedHashSet<String>()
    val on = state.on

    /** After Android closed the app in the middle of a drive. A drive that nobody ended is over after some hours. */
    fun begin() { file.getLong("since", 0).takeIf { it > 0 }?.let { since -> if (now.millis() - since < LONGEST) start(byCar(), quiet = true) else stop() } }
    fun byCar() = file.getBoolean("car", false)

    fun start(car: Boolean, quiet: Boolean = false) {
        if (state.on.value || profiles.kids) return
        val since = now.millis()
        if (!quiet) file.edit { putLong("since", since).putBoolean("car", car) }
        state.on.value = true
        read.clear()
        reading = scope.launch {
            if (car && !quiet && shabbat.active().not()) speaker.say(LocalizedText("מצב נהיגה פועל.", "Driving mode is on.").inLanguage(texts.screenLanguage))
            alerts.now.collect { all -> all.forEach { alert -> fresh(alert, since).forEach { tell(it) } } }
        }
    }

    fun stop() {
        state.on.value = false
        reading?.cancel(); reading = null
        file.edit { clear() }
    }

    /** A Bluetooth device came or went. Only the ones that the user marked as the car count. */
    suspend fun bluetooth(name: String, connected: Boolean) {
        val set = settings.current()
        if (!set.driving || name !in set.cars) return
        if (connected) start(car = true) else if (state.on.value && byCar()) stop()
    }

    private class Said(val who: String, val text: String, val app: String)

    private suspend fun fresh(alert: Alert, since: Long): List<Said> {
        if (!alert.isMessage) return emptyList()
        val people = settings.current().drivingPeople.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return alert.lines.filter { it.time >= since && it.sender.trim().lowercase() in people && read.add("${alert.app}|${it.sender}|${it.time}|${it.text.hashCode()}") }.map { line ->
            val group = IncomingMessages.cleanTitle(alert.title).takeIf { alert.isGroup && !same(line.sender, alert.title) }
            Said(line.sender.trim() + (group?.let { " ($it)" } ?: ""), line.text, alert.app)
        }.also { if (read.size > 500) read.clear() }
    }
    private fun same(sender: String, title: String) = sender.trim().equals(IncomingMessages.cleanTitle(title), true)

    private suspend fun tell(said: Said) {
        // Not into a call, and not into the user's own words.
        withTimeoutOrNull(WAIT) { while (speaker.speaking.value || !hardware.mayTalk()) delay(500) } ?: return
        if (!state.on.value || profiles.kids || shabbat.active()) return
        val locked = if (device.isLocked()) settings.current().lockedReading else LockedReading.FULL
        if (locked == LockedReading.OFF) return
        speaker.say(words(said.who, said.text, said.app, locked == LockedReading.NAMES).inLanguage(texts.screenLanguage))
        delay(300)
        withTimeoutOrNull(WAIT) { speaker.awaitQuiet() }
    }

    internal companion object {
        const val LONGEST = 12 * 60 * 60_000L
        const val WAIT = 60_000L
        private val LINK = Regex("""(?:https?://|www\.)\S+|\b[\w-]+\.(?:com|co|net|org|io|me|ly|il|gov|info|app)\b(?:/\S*)?""", RegexOption.IGNORE_CASE)

        fun words(who: String, text: String, app: String, nameOnly: Boolean): LocalizedText {
            if (nameOnly) return LocalizedText("הודעה חדשה מ-$who.", "New message from $who.")
            if (MessageFilter.isPrivate(app, who, text)) return LocalizedText("הודעה מ-$who. יש בה קוד או פרטים של בנק, אז לא אקריא אותה.", "A message from $who. It has a code or bank details, so I will not read it.")
            val short = text.replace('\n', ' ').trim().let { if (it.length > 300) it.take(300) + "…" else it }
            return LocalizedText("$who: ${LINK.replace(short, "קישור")}", "$who: ${LINK.replace(short, "a link")}")
        }
    }
}
