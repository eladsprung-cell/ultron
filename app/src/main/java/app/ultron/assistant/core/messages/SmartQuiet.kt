package app.ultron.assistant.core.messages

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds notifications that can wait, and tells about all of them every few hours.
 *
 * Holding is Android's own "snooze": Android keeps the notification and brings it back by itself at the time that was set,
 * also when Ultron is stopped or deleted. So nothing can get lost, and no text is kept here, only numbers that recognize what already came back.
 */
@Singleton
class SmartQuiet @Inject constructor(
    @ApplicationContext context: Context, private val alerts: Alerts, private val settings: SettingsStore, private val gate: Gate, private val now: Now,
) {
    private val file = context.getSharedPreferences("smart_quiet", Context.MODE_PRIVATE)
    private val lock = Mutex()
    /** When the next summary comes. 0 while nothing is held. */
    val next get() = file.getLong(NEXT, 0)

    private fun on(set: UltronSettings) = set.smartQuiet && !gate.kids

    /** Looks at what is on the phone now. True when a new waiting time began, so that somebody must look again at [next]. */
    suspend fun seen(all: List<Alert>): Boolean = lock.withLock {
        val set = settings.current()
        if (!on(set)) return@withLock false
        val time = now.millis()
        // The summary is late, for example because the phone slept. What came back stays.
        if (next != 0L && time >= next) return@withLock false
        val back = file.getStringSet(BACK, emptySet()).orEmpty()
        val wait = all.filter { print(it) !in back && !important(it, set) }
        if (wait.isEmpty()) return@withLock false
        val starts = next == 0L
        if (starts) file.edit(commit = true) { putLong(NEXT, time + set.quietEvery * 60_000L) }
        // A minute later than the summary, so that the summary can still count them.
        file.edit(commit = true) { putStringSet(HELD, file.getStringSet(HELD, emptySet()).orEmpty() + wait.map { it.key.hashCode().toString() }) }
        wait.forEach { alerts.hold(it.key, next + SPARE - time) }
        starts
    }

    /** What was held, when it is time to tell. The phone may have been late, so what already came back counts too. */
    suspend fun due(): LocalizedText? = lock.withLock {
        if (next == 0L || now.millis() < next) return@withLock null
        val keys = file.getStringSet(HELD, emptySet()).orEmpty()
        val held = these(keys)
        file.edit(commit = true) { putLong(NEXT, 0); remove(HELD); putStringSet(LAST, keys); putStringSet(BACK, (alerts.held() + alerts.now.value).map(::print).toSet()) }
        if (held.isEmpty() || !on(settings.current())) null else counts(held)
    }

    private fun these(keys: Set<String>) = (alerts.held() + alerts.now.value).distinctBy { it.key }.filter { it.key.hashCode().toString() in keys }
    /** Everything that waits now, and what came back with the last summary and is still there. */
    fun list(): List<Alert> = these(file.getStringSet(HELD, emptySet()).orEmpty() + file.getStringSet(LAST, emptySet()).orEmpty()).sortedByDescending { it.time }

    companion object {
        private const val NEXT = "next"; private const val BACK = "back"; private const val HELD = "held"; private const val LAST = "last"; private const val SPARE = 60_000L

        /** Recognizes one notification with one content. Not the content itself. */
        internal fun print(alert: Alert) = "${alert.key.hashCode()}-${alert.lines.joinToString { it.text }.hashCode()}"

        /** Calls, alarms, codes, money and everything the user chose come through at once. In doubt it is important. */
        fun important(alert: Alert, set: UltronSettings): Boolean = alert.urgent || alert.app in set.quietApps || alert.lines.isEmpty() || alert.lines.any { MessageFilter.isPrivate(alert.app, it.sender, it.text) } ||
            set.quietPeople.any { person -> NameMatcher.find(person, listOf(alert)) { listOf(IncomingMessages.cleanTitle(it.title)) + it.lines.map { line -> line.sender } }.isNotEmpty() }

        /** "WhatsApp: Dani 3, Family 5. Instagram: 4". Only names and numbers. */
        fun counts(held: List<Alert>): LocalizedText {
            val rows = held.groupBy { it.appName }.map { (app, of) ->
                val people = of.filter { it.isMessage }.groupBy { IncomingMessages.cleanTitle(it.title) }.map { (name, theirs) -> "$name ${theirs.sumOf { it.lines.size.coerceAtLeast(1) }}" }
                "$app: " + (people.ifEmpty { listOf("${of.size}") }).joinToString(", ")
            }.joinToString(". ")
            return LocalizedText("חיכו לך ${held.size} התראות. $rows", if (held.size == 1) "1 notification waited. $rows" else "${held.size} notifications waited. $rows")
        }
    }
}
