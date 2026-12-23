package app.ultron.assistant.core.calls

import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.drive.DrivingState
import app.ultron.assistant.core.handy.ShabbatMode
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.di.MainScope
import dagger.Lazy
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class CallerMode { OFF, HEADPHONES, ALWAYS }

/** A call that is ringing now, from its notification. [who] is what the phone shows: a name or a number. */
data class Ring(val key: String, val app: String, val who: String)

/** The phone side of a call. Tests bring their own. */
interface CallPhone {
    /** A call is ringing, and no other call is going on. */
    fun ringing(): Boolean
    fun headphones(): Boolean
    /** Puts the ringtone down to the quietest step, or off. [loud] brings back what it was. */
    fun quieter(off: Boolean)
    fun loud()
    fun answer(): Boolean
    /** A call is going on, of the phone or of a chat app. */
    fun active(): Boolean = false
    /** Presses a button of the call that is going on: in its notification, or on its own screen. */
    suspend fun press(button: CallButton, on: Boolean): Pressed = Pressed.NOT_FOUND
    /** Null when Android first needs the permission. */
    fun decline(): Boolean?
}

/** Says who is calling, and then listens for one word. */
@Singleton
class Caller @Inject constructor(
    private val phone: CallPhone, private val speaker: Speaker, private val ears: SpeechToText, private val settings: SettingsStore, private val registry: Lazy<ActionRegistry>, private val device: DeviceState,
    private val driving: DrivingState, private val shabbat: ShabbatMode, private val box: AlertBox, private val texts: SpokenTexts, private val now: Now, private val engine: Lazy<app.ultron.assistant.core.chat.ChatEngine>, @param:MainScope private val scope: CoroutineScope,
) {
    private var current: String? = null
    private var job: Job? = null
    /** While it listens for the word, the wake word must not take the microphone. */
    @Volatile var listening = false
        private set

    /** The call that rings now. */
    @Volatile var ring: Ring? = null
        private set

    fun seen(ring: Ring?) {
        this.ring = ring
        if (ring?.key == current) return
        current = ring?.key
        val before = job
        job = scope.launch {
            before?.let { it.cancel(); it.join() }
            if (ring != null) announce(ring)
        }
    }

    private suspend fun allowed(): Boolean {
        val set = settings.current()
        val mode = when {
            driving.on.value -> true
            set.callerMode == CallerMode.ALWAYS -> true
            set.callerMode == CallerMode.HEADPHONES -> phone.headphones()
            else -> false
        }
        if (!mode || registry.get().kids || box.doNotDisturb() || shabbat.active() || device.isLocked() && !set.callerLocked) return false
        val hour = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).hour
        return !(if (set.quietFrom <= set.quietTo) hour in set.quietFrom until set.quietTo else hour >= set.quietFrom || hour < set.quietTo)
    }

    private suspend fun announce(ring: Ring) {
        // The notification can come a moment before the phone starts to ring.
        withTimeoutOrNull(3_000) { while (!phone.ringing()) delay(100) } ?: return
        if (!allowed()) return
        var silent = false
        try {
            phone.quieter(off = false)
            val name = name(ring.who, settings.current().callerNumbers)
            speaker.stop()
            speaker.say(LocalizedText("${name.hebrew} בטלפון. לענות, לדחות או שקט?", "${name.english} is calling. Answer, decline or silence?").inLanguage(texts.screenLanguage))
            delay(200)
            repeat(3) {
                // Its own voice must be over before it listens, so that it cannot answer the call by itself.
                withTimeoutOrNull(15_000) { speaker.awaitQuiet() } ?: return
                delay(400)
                if (!phone.ringing()) return
                val word = listen()
                sentence?.let { engine.get().send(it, spoken = true); return }
                when (word) {
                    Word.ANSWER -> { registry.get().run("call_answer", byUser = true).let { if (it is app.ultron.assistant.core.action.ActionResult.Done) return; problem(it) } }
                    Word.DECLINE -> { registry.get().run("call_decline", byUser = true).let { if (it is app.ultron.assistant.core.action.ActionResult.Done) return; problem(it) } }
                    Word.SILENCE -> { silent = true; phone.quieter(off = true); while (phone.ringing()) delay(300); return }
                    null -> Unit
                }
            }
        } finally {
            // Silence stays until the ringing is over. The volume comes back after it.
            if (silent || !phone.ringing()) phone.loud() else scope.launch { withTimeoutOrNull(90_000) { while (phone.ringing()) delay(300) }; phone.loud() }
        }
    }

    private fun problem(result: app.ultron.assistant.core.action.ActionResult) = speaker.say(texts.result(result, texts.screenLanguage))

    /** "Decline and tell him ..." is a whole command, and goes the way of every spoken command. */
    private var sentence: String? = null
    private suspend fun listen(): Word? {
        sentence = null
        val set = settings.current()
        var word: Word? = null
        listening = true
        try {
            withTimeoutOrNull(12_000) {
                ears.listen(ListenOptions(set.speechLanguage, texts.screenLanguage, 1, waitSeconds = 6)).collect { event ->
                    when (event) {
                        is SpeechEvent.Final -> { word = word(event.text); if (word == null && set.declineText && Declining.COMMAND.matches(event.text.trim())) sentence = event.text }
                        SpeechEvent.Cancelled -> word = Word.SILENCE
                        else -> Unit
                    }
                }
            }
        } finally { listening = false }
        return word
    }

    enum class Word { ANSWER, DECLINE, SILENCE }

    companion object {
        private val ANSWER = setOf("answer", "answer it", "answer the call", "pick up", "pick it up", "take it", "ענה", "עני", "תענה", "תעני", "לענות", "תענה לשיחה", "תעני לשיחה", "ענה לשיחה")
        private val DECLINE = setOf("decline", "decline it", "reject", "reject it", "hang up", "דחה", "דחי", "תדחה", "תדחי", "לדחות", "תנתק", "תנתקי", "נתק", "נתקי", "סרב", "סרבי", "תסרב", "תסרבי", "דחה את השיחה", "תדחה את השיחה", "תדחי את השיחה")
        private val SILENCE = setOf("silence", "silent", "quiet", "be quiet", "mute", "ignore", "ignore it", "שקט", "בשקט", "תשתיק", "תשתיקי", "השתק", "השתיקי", "תתעלם", "תתעלמי", "להשתיק")

        /** Only a whole answer counts, so that talk in the room does not pick up the phone. */
        fun word(text: String): Word? = text.lowercase().filter { it.isLetter() || it == ' ' }.replace(Regex(" +"), " ").trim().removePrefix("ultron ").removePrefix("אולטרון ").removeSuffix(" please").removeSuffix(" בבקשה").trim().let {
            when (it) { in ANSWER -> Word.ANSWER; in DECLINE -> Word.DECLINE; in SILENCE -> Word.SILENCE; else -> null }
        }

        fun name(who: String, numbers: Boolean): LocalizedText {
            val shown = who.filterNot { it.isISOControl() || it in '\u200E'..'\u200F' || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }.trim()
            val digits = shown.count(Char::isDigit)
            val number = digits >= 3 && shown.none(Char::isLetter)
            return when {
                number && numbers -> shown.filter(Char::isDigit).toList().joinToString(" ").let { LocalizedText(it, it) }
                number || shown.none(Char::isLetterOrDigit) -> LocalizedText("מספר לא מוכר", "Unknown number")
                else -> shown.take(60).let { LocalizedText(it, it) }
            }
        }
    }
}
