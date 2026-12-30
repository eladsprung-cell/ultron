package app.ultron.assistant.core.names

import android.content.Context
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [people] has how many calls there were with each one in the last months. No number and no message is kept. */
data class Known(val people: Map<String, Int>, val apps: List<String>, val at: Long)

/**
 * The names of the user's contacts and apps, learned when the user presses a button. They help twice: the speech recognizer
 * expects them, and a name that fits several people, or nobody, is understood from who is usually called.
 * The file stays on this phone, out of the backup, and never goes to Gemini.
 */
@Singleton
class KnownPeople @Inject constructor(
    @ApplicationContext context: Context, private val contacts: dagger.Lazy<Contacts>, private val apps: dagger.Lazy<AppFinder>, private val calls: dagger.Lazy<CallHistory>,
    private val device: DeviceState, private val gate: app.ultron.assistant.core.action.Gate, @param:MainScope private val scope: CoroutineScope,
) {
    private val file = File(context.filesDir, "known_people.txt")
    private val mutable = MutableStateFlow<Known?>(null)
    /** Null until something was learned. */
    val known: StateFlow<Known?> = mutable
    @Volatile private var busy = false

    init { scope.launch { mutable.value = withContext(Dispatchers.IO) { runCatching { read(file.readText()) }.getOrNull() } } }

    suspend fun learn(now: Long = System.currentTimeMillis()): Boolean {
        if (!device.isGranted(AppPermission.CONTACTS) || busy) return false
        busy = true
        try {
            val names = contacts.get().all().map { clean(it.name) }.filter { it.isNotEmpty() }.distinct()
            val past = if (device.isGranted(AppPermission.CALL_LOG)) runCatching { calls.get().since(now - SEASON) }.getOrDefault(emptyList()) else emptyList()
            val often = past.mapNotNull { it.name?.let(::clean) }.groupingBy { it }.eachCount()
            val learned = Known(names.associateWith { often[it] ?: 0 }, runCatching { apps.get().installed() }.getOrDefault(emptyList()).map { clean(it.names.first()) }.filter { it.isNotEmpty() }.distinct(), now)
            withContext(Dispatchers.IO) { file.writeText(write(learned)) }
            mutable.value = learned
            return true
        } finally { busy = false }
    }

    suspend fun forget() { withContext(Dispatchers.IO) { file.delete() }; mutable.value = null }

    /** For the speech recognizer: the people who are called most come first. New contacts are learned once a day, after the listening. */
    fun hints(hebrew: Boolean, now: Long = System.currentTimeMillis()): ArrayList<String> {
        val learned = mutable.value.takeUnless { gate.kids } ?: return ArrayList()
        if (now - learned.at > DAY) scope.launch { runCatching { learn(now) } }
        return ArrayList(hints(learned, hebrew))
    }

    fun usual(names: List<String>): List<String> = mutable.value?.let { usual(it, names) } ?: names

    fun guess(said: String, names: List<String>): List<String> = if (mutable.value == null) emptyList() else NameMatcher.find(said, names, GUESS) { listOf(it) }.take(3)

    internal companion object {
        private const val DAY = 86_400_000L
        private const val SEASON = 120 * DAY
        private const val GUESS = 0.64
        private const val MOST = 300
        private fun clean(name: String) = name.replace(Regex("[\\t\\n\\r]"), " ").trim().take(60)

        fun hints(known: Known, hebrew: Boolean): List<String> {
            // An English recognizer cannot use a Hebrew name, and the other way round it only gets in the way.
            fun fits(name: String) = name.any(Char::isLetter) && name.any { it in 'א'..'ת' } == hebrew
            val people = known.people.entries.sortedByDescending { it.value }.map { it.key }.filter(::fits)
            return (people.flatMap { listOf(it, it.substringBefore(' ')) }.filter { it.length > 1 } + known.apps.filter(::fits)).distinct().take(MOST)
        }

        /** Only a clear difference counts: at least 5 calls, and 4 times as many as with anybody else of that name. */
        fun usual(known: Known, names: List<String>): List<String> {
            val order = names.map { it to (known.people[clean(it)] ?: 0) }.sortedByDescending { it.second }
            return if (order.size > 1 && order[0].second >= 5 && order[0].second >= 4 * order[1].second) listOf(order[0].first) else order.map { it.first }
        }

        fun write(known: Known) = (listOf("at\t${known.at}") + known.people.map { (name, count) -> "p\t$name\t$count" } + known.apps.map { "a\t$it" }).joinToString("\n")
        fun read(text: String): Known? {
            val lines = text.lines().map { it.split('\t') }
            return Known(lines.filter { it[0] == "p" && it.size == 3 }.associate { it[1] to (it[2].toIntOrNull() ?: 0) }, lines.filter { it[0] == "a" && it.size == 2 }.map { it[1] }, lines.firstOrNull { it[0] == "at" }?.getOrNull(1)?.toLongOrNull() ?: return null)
        }
    }
}
