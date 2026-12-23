package app.ultron.assistant.core.friends

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.backup.BackupFile
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class FriendMode { SAY, SHOW, OFF }
enum class NoteState { SENT, FAILED, DELIVERED, HEARD, RECEIVED }

/** [theirBox] is null until the other person agreed too. [myBox] is where this friend, and nobody else, leaves messages for us. */
data class Friend(val name: String, val keys: PublicKeys, val myBox: String, val theirBox: String?, val mode: FriendMode = FriendMode.SAY) { val id get() = keys.id }
data class Note(val id: String, val friend: String, val text: String, val at: Long, val state: NoteState) { val mine get() = state != NoteState.RECEIVED }
data class Invite(val code: String, val box: String, val until: Long)
/** Someone who used our code ([invite] is null), or whose code we typed. Nothing is connected before the user agrees. */
data class Meeting(val name: String, val keys: PublicKeys, val box: String, val safety: String, val byOurCode: Boolean)
data class FriendState(val friends: List<Friend> = emptyList(), val notes: List<Note> = emptyList(), val blocked: Map<String, String> = emptyMap(), val invite: Invite? = null, val meeting: Meeting? = null)

enum class SendOutcome { SENT, NO_NETWORK, TOO_MANY, SAME, NOT_CONNECTED }
enum class CodeOutcome { FOUND, NOT_FOUND, NO_NETWORK, OWN, ALREADY }

/** Whether the user and Ultron are talking now. Friends know this and nothing else about the chat. */
fun interface Conversing { fun now(): Boolean }

/** The parts of Android that messages between friends need. */
interface FriendHardware {
    /** Not silent, not vibrating, not in a call, and Ultron is not listening right now. */
    fun mayTalk(): Boolean
    /** Keeps the connection while the phone sleeps, and looks from time to time. */
    fun keepWatch(connected: Boolean, look: Boolean)
}

/**
 * Messages from Ultron to Ultron. What arrives is only ever text to show and to read aloud: it never reaches the
 * commands, the chat or the AI, so a friend cannot make this phone do anything.
 */
@Singleton
class FriendLink @Inject constructor(
    @ApplicationContext context: Context, private val secrets: SecretBox, private val net: FriendNet, private val hardware: FriendHardware, private val settings: SettingsStore, private val gate: Gate,
    private val profile: CurrentProfile, private val box: AlertBox, private val device: DeviceState, private val speaker: Speaker, private val texts: SpokenTexts, private val now: Now, @param:MainScope private val scope: CoroutineScope,
    private val shabbat: app.ultron.assistant.core.handy.ShabbatMode? = null,
) {
    private val file = context.getSharedPreferences("friends", Context.MODE_PRIVATE)
    private val lock = Mutex()
    internal var slow: CoroutineDispatcher = Dispatchers.Default
    private val seen = ArrayDeque<String>()
    /** Server time of the last parcel, in seconds. */
    private var since = 0L
    private var keys: FriendKeys? = null
    private val shout = Mutex()
    val state = MutableStateFlow(FriendState())

    private val loading = Mutex()
    private var loaded = false
    private val saving = Mutex()

    /** Android Keystore is slow, so nothing is opened on the thread that draws the screen. */
    suspend fun ready() = loading.withLock {
        if (loaded) return@withLock
        val json = withContext(slow) { runCatching { file.getString("all", null)?.let { JSONObject(secrets.open(it)) } }.onFailure { ErrorLog.note("friends", it) }.getOrNull() }
        runCatching { json?.let { load(it) } }.onFailure { ErrorLog.note("friends", it) }
        loaded = true
    }

    private suspend fun load(json: JSONObject) {
        keys = json.optString("keys").takeIf { it.isNotEmpty() }?.let { withContext(slow) { FriendKeys.read(it) } }
        since = json.optLong("since")
        json.optJSONArray("seen")?.let { all -> repeat(all.length()) { seen += all.getString(it) } }
        fun all(name: String) = json.optJSONArray(name)?.let { list -> List(list.length()) { list.getJSONObject(it) } }.orEmpty()
        state.value = FriendState(
            all("friends").map { Friend(it.getString("name"), PublicKeys(it.getString("lock"), it.getString("sign")), it.getString("mine"), it.optString("theirs").ifEmpty { null }, FriendMode.valueOf(it.getString("mode"))) },
            all("notes").map { Note(it.getString("id"), it.getString("friend"), it.getString("text"), it.getLong("at"), NoteState.valueOf(it.getString("state"))) },
            all("blocked").associate { it.getString("id") to it.getString("name") },
        )
    }

    /** Keys and messages are saved together, encrypted with Android Keystore, and are in no backup. */
    private suspend fun keep() = saving.withLock {
        val new = state.value
        if (new.friends.isEmpty() && new.notes.isEmpty() && new.blocked.isEmpty()) return@withLock file.edit { remove("all") }
        val json = JSONObject().put("keys", keys?.secret().orEmpty()).put("since", since).put("seen", JSONArray(seen))
            .put("friends", JSONArray(new.friends.map { JSONObject().put("name", it.name).put("lock", it.keys.lock).put("sign", it.keys.sign).put("mine", it.myBox).put("theirs", it.theirBox.orEmpty()).put("mode", it.mode.name) }))
            .put("notes", JSONArray(new.notes.map { JSONObject().put("id", it.id).put("friend", it.friend).put("text", it.text).put("at", it.at).put("state", it.state.name) }))
            .put("blocked", JSONArray(new.blocked.map { JSONObject().put("id", it.key).put("name", it.value) }))
        withContext(slow) { file.edit(commit = true) { putString("all", secrets.seal(json.toString())) } }
    }
    private fun save(new: FriendState) { state.value = new; scope.launch { keep() } }
    private fun edit(change: (FriendState) -> FriendState) = save(change(state.value))
    private suspend fun mine() = keys ?: withContext(slow) { FriendKeys.new() }.also { keys = it }
    private suspend fun on(): Boolean { ready(); return settings.current().friends && !gate.kids }

    // --- Connecting ---

    /** A code for one person, for ten minutes. The QR code holds the same letters. */
    suspend fun invite(myName: String): Boolean = lock.withLock {
        if (!on()) return@withLock false
        val code = letters(12); val meet = random()
        val open = JSONObject().put("n", tidy(myName)).put("k", mine().public.lock).put("s", mine().public.sign).put("b", meet).put("until", now.millis() + INVITE).toString()
        try {
            // The slow, password-based lock makes guessing the code hopeless, also for the server.
            val sealed = withContext(slow) { BackupFile.seal(open, code.drop(4)).text() }
            net.put("$MEET${code.take(4)}", sealed)
        } catch (_: IOException) { return@withLock false }
        if (since == 0L) since = now.millis() / 1000 - 5
        state.value = state.value.copy(invite = Invite(code, meet, now.millis() + INVITE), meeting = null)
        true
    }
    fun closeInvite() { state.value = state.value.copy(invite = null, meeting = null) }

    /** Looks up the code of the other phone. Connects nothing yet. */
    suspend fun useCode(typed: String): CodeOutcome = lock.withLock {
        val code = typed.substringAfterLast(':').uppercase(java.util.Locale.ROOT).filter { it in LETTERS }
        if (code.length != 12 || !on()) return@withLock CodeOutcome.NOT_FOUND
        val found = try { net.fetch(listOf("$MEET${code.take(4)}"), "${now.millis() / 1000 - INVITE / 1000}") } catch (_: IOException) { return@withLock CodeOutcome.NO_NETWORK }
        val open = withContext(slow) { found.takeLast(5).reversed().firstNotNullOfOrNull { parcel -> runCatching { BackupFile.open(parcel.body.bytes(), code.drop(4))?.let(::JSONObject)?.takeIf { it.getLong("until") > now.millis() } }.getOrNull() } } ?: return@withLock CodeOutcome.NOT_FOUND
        val theirs = PublicKeys(open.getString("k"), open.getString("s"))
        if (theirs == mine().public) return@withLock CodeOutcome.OWN
        if (state.value.friends.any { it.id == theirs.id && it.theirBox != null }) return@withLock CodeOutcome.ALREADY
        if (!open.getString("b").matches(BOX)) return@withLock CodeOutcome.NOT_FOUND
        state.value = state.value.copy(meeting = Meeting(tidy(open.getString("n")), theirs, open.getString("b"), FriendKeys.safetyNumber(theirs, mine().public), byOurCode = false))
        CodeOutcome.FOUND
    }

    /** The user's own yes. Our side of the connection; it works only after the other person agreed too. */
    suspend fun agree(myName: String): Boolean = lock.withLock {
        ready()
        val meeting = state.value.meeting ?: return@withLock false
        val my = random()
        val word = JSONObject().put("t", if (meeting.byOurCode) "accept" else "join").put("n", tidy(myName)).put("k", mine().public.lock).put("s", mine().public.sign).put("b", my)
        try { post(meeting.box, meeting.keys, word) } catch (_: IOException) { return@withLock false }
        if (since == 0L) since = now.millis() / 1000 - 5
        edit { old ->
            val others = old.friends.filter { it.id != meeting.keys.id }
            old.copy(friends = others + Friend(free(meeting.name, others), meeting.keys, my, meeting.box.takeIf { meeting.byOurCode }), blocked = old.blocked - meeting.keys.id, meeting = null, invite = null)
        }
        true
    }
    fun refuse() = closeInvite()

    /** Works at once on this phone, also without internet. The other phone is told when it can be. */
    suspend fun disconnect(id: String, block: Boolean = false) = lock.withLock {
        val friend = state.value.friends.find { it.id == id } ?: return@withLock
        edit { old -> old.copy(friends = old.friends - friend, notes = old.notes.filter { it.friend != id }, blocked = if (block) old.blocked + (id to friend.name) else old.blocked) }
        if (friend.theirBox != null) try { post(friend.theirBox, friend.keys, JSONObject().put("t", "bye")) } catch (_: IOException) { }
    }
    fun unblock(id: String) = edit { it.copy(blocked = it.blocked - id) }
    fun change(id: String, edit: (Friend) -> Friend) = edit { old -> old.copy(friends = old.friends.map { if (it.id == id) edit(it) else it }) }
    fun rename(id: String, name: String) { val new = tidy(name); if (name.isNotBlank()) change(id) { it.copy(name = free(new, state.value.friends.filter { other -> other.id != id })) } }
    fun deleteNotes() = edit { it.copy(notes = emptyList()) }

    // --- Sending ---

    suspend fun send(id: String, text: String): SendOutcome = lock.withLock {
        val friend = state.value.friends.find { it.id == id }
        val to = friend?.theirBox
        if (friend == null || to == null || !on()) return@withLock SendOutcome.NOT_CONNECTED
        val words = text.trim().take(MOST_LETTERS)
        val recent = state.value.notes.filter { it.mine && it.state != NoteState.FAILED && now.millis() - it.at < 60_000 }
        if (recent.any { it.friend == id && it.text == words }) return@withLock SendOutcome.SAME
        if (recent.size >= PER_MINUTE) return@withLock SendOutcome.TOO_MANY
        val note = Note(random().take(12), id, words, now.millis(), NoteState.SENT)
        val outcome = try { post(to, friend.keys, JSONObject().put("t", "msg").put("i", note.id).put("x", words)); SendOutcome.SENT } catch (_: TooManyMessages) { SendOutcome.TOO_MANY } catch (_: IOException) { SendOutcome.NO_NETWORK }
        edit { it.copy(notes = (it.notes + if (outcome == SendOutcome.SENT) note else note.copy(state = NoteState.FAILED)).takeLast(KEPT)) }
        outcome
    }

    private suspend fun post(to: String, keys: PublicKeys, word: JSONObject) {
        val sealed = mine().let { my -> withContext(slow) { my.seal(word.put("at", now.millis()).toString(), keys) } }
        net.put(to, sealed)
    }

    // --- Receiving ---

    private fun boxes(state: FriendState) = state.friends.map { it.myBox } + listOfNotNull(state.invite?.takeIf { it.until > now.millis() }?.box)

    /** Runs while Ultron is open. The service and the alarm only make sure that it stays open. */
    fun start() {
        scope.launch {
            ready()
            combine(state, settings.settings, profile.id) { state, set, _ -> Triple(if (set.friends && !gate.kids) boxes(state) else emptyList(), set.friendsFast, state.friends.isNotEmpty()) }.distinctUntilChanged().collectLatest { (boxes, fast, any) ->
                hardware.keepWatch(connected = boxes.isNotEmpty() && any && fast, look = boxes.isNotEmpty() && any)
                // A code on the screen needs the connection, also when it is off for messages.
                if (boxes.isEmpty() || !fast && state.value.invite == null) return@collectLatest
                var wait = 2_000L
                while (true) {
                    val from = now.millis()
                    try { net.listen(boxes, "$since") { take(it) } } catch (_: IOException) { }
                    if (now.millis() - from > 60_000) wait = 2_000L
                    delay(wait)
                    wait = (wait * 2).coerceAtMost(300_000)
                }
            }
        }
    }

    /** One look, for the times without a connection. */
    suspend fun look() {
        if (!on()) return
        val boxes = boxes(state.value).ifEmpty { return }
        try { net.fetch(boxes, "$since") } catch (_: IOException) { return }.forEach { take(it) }
        keep() // Android may close Ultron right after this.
    }

    internal suspend fun take(parcel: Parcel) {
        val loud = lock.withLock { read(parcel) } ?: return
        // Reading aloud takes long, and the next message must not wait for it.
        scope.launch { aloud(loud.first, loud.second) }
    }

    /** Returns what should also be read aloud. */
    private suspend fun read(parcel: Parcel): Pair<Friend, Note>? {
        if (!on() || parcel.body.length > 6_000) return null
        since = maxOf(since, minOf(parcel.time, now.millis() / 1000 + 60))
        val opened = withContext(slow) { keys?.open(parcel.body) } ?: return null
        val word = try { JSONObject(opened.claimed) } catch (_: JSONException) { return null }
        // The server could keep a message and hand it over again much later.
        if (now.millis() - word.optLong("at") !in -OLDEST_AHEAD..OLDEST) return null
        try {
            state.value.invite?.takeIf { it.box == parcel.box && it.until > now.millis() }?.let { join(word, opened); return null }
            val friend = state.value.friends.find { it.myBox == parcel.box } ?: return null
            if (!opened.isFrom(friend.keys)) return null
            when (word.optString("t")) {
                "accept" -> if (friend.theirBox == null && word.getString("b").matches(BOX)) {
                    change(friend.id) { it.copy(theirBox = word.getString("b")) }
                    tell("friend-${friend.id}", LocalizedText("${friend.name} ואתם מחוברים", "You and ${friend.name} are connected"))
                }
                "bye" -> edit { old -> old.copy(friends = old.friends - friend, notes = old.notes.filter { it.friend != friend.id }) }
                "got" -> receipt(friend, word.getString("i"), NoteState.DELIVERED)
                "heard" -> receipt(friend, word.getString("i"), NoteState.HEARD)
                "msg" -> return message(friend, word, parcel)
            }
        } catch (_: JSONException) { }
        return null
    }

    private suspend fun join(word: JSONObject, opened: FriendKeys.Opened) {
        val who = PublicKeys(word.getString("k"), word.getString("s"))
        val meeting = state.value.meeting
        // One code is for one person: a second one cannot take the place of the first.
        if (word.optString("t") != "join" || !opened.isFrom(who) || who.id in state.value.blocked || meeting != null || !word.getString("b").matches(BOX)) return
        state.value = state.value.copy(meeting = Meeting(tidy(word.getString("n")), who, word.getString("b"), FriendKeys.safetyNumber(who, mine().public), byOurCode = true))
    }

    private fun receipt(friend: Friend, id: String, new: NoteState) = edit { old -> old.copy(notes = old.notes.map { if (it.id == id && it.friend == friend.id && it.mine && it.state != NoteState.HEARD) it.copy(state = new) else it }) }

    private suspend fun message(friend: Friend, word: JSONObject, parcel: Parcel): Pair<Friend, Note>? {
        val id = word.getString("i").take(24)
        val key = "${friend.id.take(6)}$id"
        if (key in seen || friend.theirBox == null) return null
        // Also when it is dropped: it must not come back when the friend is turned on again.
        seen += key
        while (seen.size > 600) seen.removeFirst()
        if (friend.mode == FriendMode.OFF) return null.also { save(state.value) }
        val time = parcel.time * 1000
        // Counted by the server's clock, so that messages from hours without internet still arrive together.
        if (state.value.notes.count { it.friend == friend.id && !it.mine && time - it.at in 0..60_000 } >= PER_MINUTE) return null
        val text = word.getString("x").filter { it == '\n' || !it.isISOControl() }.replace('\n', ' ').trim().take(MOST_LETTERS).ifEmpty { return null }
        val note = Note(id, friend.id, text, time, NoteState.RECEIVED)
        edit { it.copy(notes = (it.notes + note).takeLast(KEPT)) }
        tell("friend-$id", LocalizedText("האולטרון של ${friend.name}: $text", "${friend.name}'s Ultron: $text"))
        scope.launch { quietly(friend, "got", id) }
        return if (friend.mode == FriendMode.SAY && now.millis() - time < FRESH) friend to note else null
    }

    private suspend fun quietly(friend: Friend, what: String, id: String) { try { post(friend.theirBox ?: return, friend.keys, JSONObject().put("t", what).put("i", id)) } catch (_: IOException) { } }

    private suspend fun quiet(): Boolean {
        val set = settings.current()
        val hour = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).hour
        return box.doNotDisturb() || shabbat?.active() == true || if (set.quietFrom <= set.quietTo) hour in set.quietFrom until set.quietTo else hour >= set.quietFrom || hour < set.quietTo
    }
    private suspend fun tell(id: String, text: LocalizedText) = box.show(id, text.inLanguage(texts.screenLanguage), sound = !quiet())

    private suspend fun aloud(friend: Friend, note: Note) = shout.withLock {
        // Never into the user's own conversation with Ultron, and only while it is still news.
        withTimeoutOrNull(FRESH) { while (speaker.speaking.value || !hardware.mayTalk()) delay(1_000) } ?: return@withLock
        val set = settings.current()
        if (!on() || quiet() || device.isLocked() && !set.friendsLocked || MessageFilter.hasCode(note.text) || state.value.friends.find { it.id == friend.id }?.mode != FriendMode.SAY) return@withLock
        val words = LocalizedText("האולטרון של ${friend.name} אומר: ${note.text}", "${friend.name}'s Ultron says: ${note.text}").inLanguage(texts.screenLanguage)
        val from = System.nanoTime()
        speaker.say(words)
        delay(300)
        withTimeoutOrNull(120_000) { speaker.awaitQuiet() } ?: return@withLock
        // Stopped in the middle, or no voice at all: then it was not heard.
        if ((System.nanoTime() - from) / 1_000_000 >= 300 + words.length * SPEECH) quietly(friend, "heard", note.id)
    }

    internal companion object {
        const val MOST_LETTERS = 300
        const val PER_MINUTE = 6
        private const val KEPT = 60
        private const val INVITE = 10 * 60_000L
        private const val OLDEST = 13 * 3_600_000L
        private const val OLDEST_AHEAD = 10 * 60_000L
        private const val FRESH = 2 * 60_000L
        /** Even a fast voice needs this many milliseconds for a letter. */
        private const val SPEECH = 25
        private const val MEET = "ultron-meet-"
        private const val LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        private val BOX = Regex("[A-Za-z0-9_-]{20,40}")
        private val chance = SecureRandom()
        private fun letters(count: Int) = String(CharArray(count) { LETTERS[chance.nextInt(LETTERS.length)] })
        private fun random() = ByteArray(18).also(chance::nextBytes).text()
        /** A name is only letters: it is read aloud and shown in questions. */
        fun tidy(name: String) = name.map { if (it.isLetterOrDigit() || it in "-'׳" || Character.getType(it) == Character.NON_SPACING_MARK.toInt()) it else ' ' }.joinToString("").trim().replace(Regex(" +"), " ").take(24).ifEmpty { "Ultron" }
        private fun free(name: String, others: List<Friend>): String = if (others.none { it.name.equals(name, true) }) name else (2..99).first { n -> others.none { it.name.equals("$name $n", true) } }.let { "$name $it" }
    }
}
