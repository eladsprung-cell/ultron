package app.ultron.assistant.core.messages

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.routine.Proactive
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import javax.inject.Inject
import javax.inject.Singleton

/** Translates messages in other languages on the phone. The text is only shown, so nothing in it can be a command. */
@Singleton
class ForeignMessages @Inject constructor(
    private val alerts: Alerts, private val settings: SettingsStore, private val gate: Gate, private val device: DeviceState, private val translator: Translator,
    private val box: AlertBox, private val speaker: Speaker, private val texts: SpokenTexts, private val proactive: dagger.Lazy<Proactive>,
) {
    private val seen = LinkedHashSet<String>()

    suspend fun allowed(app: String, person: String): Boolean {
        val set = settings.current(); val chat = ChatApp.of(app) ?: return false
        return set.translateIn && !gate.kids && chat.name in set.translateApps && (Replies.EVERYONE in set.translatePeople || set.translatePeople.any { NameMatcher.find(it, listOf(person)) { listOf(it) }.isNotEmpty() })
    }

    suspend fun seen(all: List<Alert>) {
        for (alert in all.filter { it.isMessage && it.lines.isNotEmpty() }) {
            val print = SmartQuiet.print(alert)
            if (print in seen) continue
            seen += print; if (seen.size > 200) seen.remove(seen.first())
            val person = IncomingMessages.cleanTitle(alert.title); val line = alert.lines.last()
            // On a locked phone the text could be seen by anyone, so it waits for the question "translate the last message".
            if (!allowed(alert.app, person) || device.isLocked() || MessageFilter.isPrivate(alert.app, line.sender, line.text)) continue
            val from = translator.language(line.text) ?: continue
            if (from == "he" || from == "iw" || from == "en") continue
            // Alone it downloads a language only on Wi-Fi.
            val said = (translator.translateFrom(line.text, from, texts.screenLanguage, wifiOnly = true) as? Translated.Text)?.text ?: continue
            box.show("translated-${alert.key.hashCode()}", "$person: $said", sound = false)
            if (settings.current().translateAloud && proactive.get().goodMoment()) speaker.say("$person: $said")
        }
    }

    /** The newest message that is still in the notifications. */
    suspend fun last(person: String?): Pair<String, Translated>? {
        val alert = alerts.now.value.filter { it.isMessage && it.lines.isNotEmpty() && ChatApp.of(it.app) != null }
            .filter { one -> person == null || NameMatcher.find(person, listOf(one)) { listOf(IncomingMessages.cleanTitle(it.title)) }.isNotEmpty() }
            .filterNot { one -> one.lines.last().let { MessageFilter.isPrivate(one.app, it.sender, it.text) } }.maxByOrNull { it.time } ?: return null
        val text = alert.lines.last().text
        val from = translator.language(text) ?: Language.dominant(text)?.let { if (it == Language.HEBREW) "he" else "en" } ?: return IncomingMessages.cleanTitle(alert.title) to Translated.Failed
        val mine = texts.screenLanguage
        val same = (from == "he" || from == "iw") && mine == Language.HEBREW || from == "en" && mine == Language.ENGLISH
        val to = if (!same) mine else if (mine == Language.HEBREW) Language.ENGLISH else Language.HEBREW
        return IncomingMessages.cleanTitle(alert.title) to translator.translateFrom(text, from, to, wifiOnly = false)
    }
}
