package app.ultron.assistant.core.situation

import android.content.Context
import android.media.AudioManager
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.phone.Earbuds
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.speech.Manner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** What is going on around the user, and how Ultron answers because of it. He chooses it by himself for every answer. */
enum class Situation(val title: LocalizedText, val does: LocalizedText, val manner: Manner = Manner.NORMAL) {
    MEETING(LocalizedText("פגישה", "Meeting"), LocalizedText("עונה רק על המסך", "answering only on the screen")),
    NOISE(LocalizedText("רעש", "Noise"), LocalizedText("מדבר חזק יותר", "speaking louder"), Manner.LOUD),
    NIGHT(LocalizedText("לילה", "Night"), LocalizedText("מדבר בשקט", "speaking softly"), Manner.SOFT),
    HURRY(LocalizedText("ממהרים", "Hurry"), LocalizedText("עונה בקצרה", "answering briefly")),
    MUSIC(LocalizedText("מוזיקה", "Music"), LocalizedText("מחליף שירים ומשנה את הקול בלי לדבר", "changing songs and the volume without a word")),
}

/** How loud the room is when nobody speaks. Only this one number is kept, and only in memory. The wake word measures it. */
object Ambient {
    @Volatile private var floor = 0f
    @Volatile private var at = 0L

    fun heard(level: Float) { floor = level; at = System.nanoTime() }

    @Volatile private var played = 0L
    /** Listening may pause the music, so it is remembered for a moment that something was playing. */
    fun music() { played = System.nanoTime() }
    fun musicWasOn() = played != 0L && System.nanoTime() - played < 20_000_000_000

    /** 0 when nothing was measured in the last minute. */
    fun level() = if (at != 0L && System.nanoTime() - at < 60_000_000_000) floor else 0f

    /**
     * Android asks phones to give 2,500 for a sound of 90 decibels, so this is about 66 decibels: a shower, a hood or a busy street.
     * It has to go on for about 20 seconds.
     */
    const val LOUD = 160f
}

/**
 * Nothing runs in the background: it looks only when Ultron is about to answer. The user can correct him, and after two
 * corrections of the same kind he stops doing it.
 */
@Singleton
class Situations @Inject constructor(
    @param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val calendar: CalendarBox, private val device: DeviceState, private val earbuds: Earbuds,
) {
    internal var time: () -> LocalDateTime = LocalDateTime::now
    internal var silenced: () -> Boolean = { context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL }
    internal var noise: () -> Float = Ambient::level
    internal var playing: () -> Boolean = { context.getSystemService(AudioManager::class.java).isMusicActive || Ambient.musicWasOn() }
    internal var clock: () -> Long = { System.nanoTime() / 1_000_000 }
    /** When the user cut off an answer. Two in five minutes: short answers for the next ten. */
    private val cuts = ArrayDeque<Long>()
    @Volatile private var hurryUntil = Long.MIN_VALUE

    fun interrupted() = synchronized(cuts) {
        val now = clock()
        cuts.addLast(now)
        while (now - cuts.first() > CUTS_MILLIS) cuts.removeFirst()
        if (cuts.size >= 2) hurryUntil = now + HURRY_MILLIS
    }

    /** What the user said about it himself. It lasts for an hour, also when the automatic modes are off. */
    @Volatile private var chosen: Pair<Situation, Long>? = null
    fun choose(mode: Situation?) {
        chosen = mode?.let { it to clock() + CHOSEN_MILLIS }
        if (mode == null) synchronized(cuts) { cuts.clear(); hurryUntil = Long.MIN_VALUE }
    }
    private fun said() = chosen?.takeIf { clock() < it.second }?.first

    private fun hurried(on: UltronSettings) = said() == Situation.HURRY || said() == null && on.autoModes && Situation.HURRY.name !in on.modesOff && clock() < hurryUntil
    suspend fun brief() = hurried(settings.current())

    /** "Next" and "louder" are heard in the music itself. Words over it would only disturb. */
    suspend fun wordless(action: String): Boolean {
        val on = settings.current()
        if (!on.autoModes || Situation.MUSIC.name in on.modesOff) return false
        return action in MUSIC_ITSELF || action in SOUND && playing()
    }

    /** The mode of this answer, and the one of the answer before, which "louder" is about. */
    private var last: Pair<Situation, Long>? = null
    private var before: Pair<Situation, Long>? = null

    suspend fun now(): Situation? {
        val on = settings.current()
        before = last
        last = null
        said()?.let { return it }
        if (!on.autoModes) return null
        return find(on)?.also { last = it to System.nanoTime() }
    }

    private suspend fun find(on: UltronSettings): Situation? {
        val now = time()
        fun allowed(one: Situation) = one.name !in on.modesOff
        return when {
            // Nobody else hears earbuds, and in them his voice is loud enough.
            runCatching { earbuds.connected() }.getOrNull() != null -> null
            // Many events are no meetings. Together with a phone that was silenced, it is one.
            allowed(Situation.MEETING) && silenced() && device.isGranted(AppPermission.CALENDAR) && inEvent(now) -> Situation.MEETING
            allowed(Situation.NOISE) && noise() >= Ambient.LOUD -> Situation.NOISE
            allowed(Situation.NIGHT) && (now.hour >= 23 || now.hour < 6) -> Situation.NIGHT
            hurried(on) -> Situation.HURRY
            allowed(Situation.MUSIC) && playing() -> Situation.MUSIC
            else -> null
        }
    }

    /** Only whether there is an event. Its name is not looked at. */
    private suspend fun inEvent(now: LocalDateTime) = runCatching { calendar.between(now, now.plusMinutes(1)).any { !it.allDay && it.start <= now && it.end > now } }.getOrDefault(false)

    /** The user did the opposite of what Ultron had chosen. Says so when he learned it. */
    suspend fun corrected(action: String): LocalizedText? {
        val (mode, at) = before ?: return null
        if (System.nanoTime() - at > 90_000_000_000 || UNDO[mode] != action) return null
        before = null
        val once = "${mode.name}?"
        if (once !in settings.current().modesOff) { settings.update { it.copy(modesOff = it.modesOff + once) }; return null }
        settings.update { it.copy(modesOff = it.modesOff - once + mode.name) }
        return LocalizedText(
            "הבנתי, מעכשיו מצב ${mode.title.hebrew} כבוי. אפשר להחזיר אותו בתוספות חכמות.",
            "Got it, ${mode.title.english} mode is off from now on. You can bring it back in Smart extras.",
        )
    }

    private companion object {
        const val CUTS_MILLIS = 300_000L
        const val CHOSEN_MILLIS = 3_600_000L
        const val HURRY_MILLIS = 600_000L
        val MUSIC_ITSELF = setOf("music_next", "music_previous", "music_restart", "music_seek", "music_play")
        val SOUND = setOf("volume_up", "volume_down", "volume_set", "music_pause")
        val UNDO = mapOf(Situation.NIGHT to "volume_up", Situation.NOISE to "volume_down")
    }
}
