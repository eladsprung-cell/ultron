package app.ultron.assistant

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.ultron.assistant.core.dictation.FieldResult
import app.ultron.assistant.core.dictation.FieldState
import app.ultron.assistant.core.dictation.SendCheck
import app.ultron.assistant.core.dictation.Sender
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainModel
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.data.ChatDao
import app.ultron.assistant.core.data.Conversation
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.core.data.MemoryDao
import app.ultron.assistant.core.data.Message
import app.ultron.assistant.core.lists.ListDao
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.UserList
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatMessageDao
import app.ultron.assistant.core.messages.ChatSummary
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.RecorderScreen
import app.ultron.assistant.core.messages.SendResult
import app.ultron.assistant.core.messages.SmsBox
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.schedule.AlarmClock
import app.ultron.assistant.core.schedule.ScheduleDao
import app.ultron.assistant.core.schedule.ScheduleNotifier
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.VoiceOption
import app.ultron.assistant.core.speech.VoiceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class FakeDevice(var granted: Boolean = true, var online: Boolean = true, var locked: Boolean = false) : DeviceState {
    override fun isGranted(permission: AppPermission) = granted
    override fun isOnline() = online
    override fun isLocked() = locked
}

class FakeSurroundings(override var awake: Boolean = true, override var hot: Boolean = false, override var lowBattery: Boolean = false, var busyNow: Boolean = false) : app.ultron.assistant.core.helper.Surroundings {
    val contacts = mutableListOf<String>()
    override fun busy(app: String) = busyNow
    override fun saveContact(number: String) { contacts += number }
}

class FakePreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
        transform(data.value).also { data.value = it }
}

class FakeChatDao : ChatDao {
    val conversations = MutableStateFlow(emptyList<Conversation>())
    val saved = MutableStateFlow(emptyList<Message>())
    private var nextId = 1L
    override suspend fun add(conversation: Conversation) = nextId++.also { conversations.value += conversation.copy(id = it) }
    override suspend fun add(message: Message) = nextId++.also { saved.value += message.copy(id = it) }
    override suspend fun touch(id: Long, now: Long) = Unit
    override fun messages(id: Long): Flow<List<Message>> = saved.map { all -> all.filter { it.conversationId == id } }
    override suspend fun messagesNow(id: Long) = saved.value.filter { it.conversationId == id }
    override suspend fun lastSaid(profile: Int) = saved.value.lastOrNull { one -> one.fromUser && conversations.value.any { it.id == one.conversationId && it.profile == profile } }?.text
    override suspend fun shareWithCloud(id: Long) {
        saved.value = saved.value.map { if (it.id == id) it.copy(localOnly = false) else it }
    }
    override suspend fun deleteAfter(conversationId: Long, afterId: Long) {
        saved.value = saved.value.filterNot { it.conversationId == conversationId && it.id > afterId }
    }
    override suspend fun delete(id: Long) {
        conversations.value = conversations.value.filterNot { it.id == id }
        saved.value = saved.value.filterNot { it.conversationId == id }
    }
    override fun search(pattern: String, profile: Int): Flow<List<Conversation>> = conversations
    override suspend fun deleteProfile(profile: Int) { conversations.value = conversations.value.filterNot { it.profile == profile } }
}

class FakeMemoryDao : MemoryDao {
    private val saved = MutableStateFlow(emptyList<Memory>())
    override suspend fun add(memory: Memory): Long {
        val id = (saved.value.maxOfOrNull { it.id } ?: 0) + 1
        saved.value = listOf(memory.copy(id = id)) + saved.value
        return id
    }
    override fun all(profile: Int) = kotlinx.coroutines.flow.flow { saved.collect { all -> emit(all.filter { it.profile == profile }) } }
    override suspend fun allNow(profile: Int) = saved.value.filter { it.profile == profile }
    override suspend fun everyone() = saved.value
    override suspend fun deleteProfile(profile: Int) { saved.value = saved.value.filterNot { it.profile == profile } }
    override suspend fun update(id: Long, text: String, now: Long) {
        saved.value = saved.value.map { if (it.id == id) it.copy(text = text) else it }
    }
    override suspend fun delete(id: Long): Int {
        val before = saved.value.size
        saved.value = saved.value.filterNot { it.id == id }
        return before - saved.value.size
    }
}

/** Reverses the letters, so a test can see that the plain key is not what gets stored. */
class FakeSecretBox : SecretBox {
    override fun seal(plain: String) = plain.reversed()
    override fun open(sealed: String) = sealed.reversed()
}

class FakeBrain : Brain {
    override var ready = true
    val requests = mutableListOf<BrainRequest>()
    var script: suspend FlowCollector<BrainEvent>.(act: suspend (String, Map<String, Any>) -> String) -> Unit =
        { emit(BrainEvent.Text("Hello there.")) }
    override suspend fun test(key: String) = Unit
    override suspend fun models() = listOf(BrainModel("gemini-9-flash", "Gemini 9 Flash"))
    override fun reply(request: BrainRequest, act: suspend (String, Map<String, Any>) -> String) = flow {
        requests += request
        script(act)
    }
}

/** Answers with what a test wants to be chosen: the text of the option, or null to say that it cannot be asked. */
class FakeDecider : app.ultron.assistant.core.brain.Decider {
    val inputs = mutableListOf<String>()
    val offered = mutableListOf<List<String>>()
    var sure = 0.95
    var pick: (List<String>) -> String? = { null }
    override suspend fun decide(input: String, questions: Map<String, app.ultron.assistant.core.brain.Decision>, picture: ByteArray?): Map<String, app.ultron.assistant.core.brain.Decided>? {
        inputs += input
        val options = questions.getValue("next").options
        offered += options.values.toList()
        val wanted = pick(options.values.toList()) ?: return null
        if (wanted == "finished") return mapOf("next" to app.ultron.assistant.core.brain.Decided("wait", sure = sure), "finished" to app.ultron.assistant.core.brain.Decided(yes = 0.97, sure = 0.97))
        return mapOf("next" to app.ultron.assistant.core.brain.Decided(options.entries.first { it.value == wanted }.key, sure = sure), "finished" to app.ultron.assistant.core.brain.Decided(yes = 0.02, sure = 0.98))
    }
}

class FakeEars : SpeechToText {
    var next: Flow<SpeechEvent> = emptyFlow()
    var asked = 0
    override fun listen(options: ListenOptions): Flow<SpeechEvent> = next.also { asked++ }
}

class FakeSpeaker : Speaker {
    val said = mutableListOf<String>()
    var hebrew = VoiceStatus.NEEDS_DOWNLOAD
    override val speaking = MutableStateFlow(false)
    override fun say(text: String) { said += text }
    override fun stop() = Unit
    override suspend fun voices(language: Language) = listOf(VoiceOption("${language.tag}-male-1", null, false, true))
    override suspend fun status(language: Language) = if (language == Language.HEBREW) hebrew else VoiceStatus.READY
}

class FakeScheduleDao : ScheduleDao {
    val saved = MutableStateFlow(emptyList<Scheduled>())
    private var nextId = 1L
    override suspend fun add(item: Scheduled) = nextId++.also { saved.value += item.copy(id = it) }
    override suspend fun update(item: Scheduled) { saved.value = saved.value.map { if (it.id == item.id) item else it } }
    override fun all() = saved
    override suspend fun allNow() = saved.value
    override suspend fun find(id: Long) = saved.value.find { it.id == id }
    override suspend fun delete(id: Long) { saved.value = saved.value.filterNot { it.id == id } }
}

/** Remembers what the phone was asked to wake up for. */
class FakeAlarmClock : AlarmClock {
    val armed = mutableMapOf<Long, Long>()
    override fun set(item: Scheduled) { armed[item.id] = item.at }
    override fun cancel(id: Long) { armed -= id }
}

class FakeNotifier : ScheduleNotifier {
    val missed = mutableListOf<Scheduled>()
    override fun showTimer(timer: Scheduled) = Unit
    override fun hide(id: Long) = Unit
    override fun missed(item: Scheduled) { missed += item }
}

class FakeListDao : ListDao {
    private val names = MutableStateFlow(emptyList<UserList>())
    val saved = MutableStateFlow(emptyList<ListItem>())
    private var nextId = 1L
    override fun lists() = names
    override suspend fun listsNow() = names.value
    override suspend fun add(list: UserList) { names.value = (names.value + list).distinct() }
    override suspend fun deleteList(name: String) { names.value = names.value.filterNot { it.name == name } }
    override fun items() = saved
    override suspend fun itemsNow(list: String) = saved.value.filter { it.list == list }.sortedBy { it.done }
    override suspend fun add(item: ListItem) = nextId++.also { saved.value += item.copy(id = it) }
    override suspend fun setDone(id: Long, done: Boolean) { saved.value = saved.value.map { if (it.id == id) it.copy(done = done) else it } }
    override suspend fun delete(id: Long) { saved.value = saved.value.filterNot { it.id == id } }
    override suspend fun clear(list: String) { saved.value = saved.value.filterNot { it.list == list } }
}

class FakeContacts(vararg val people: ContactNumber) : Contacts {
    override suspend fun all() = people.toList()
    var addresses = emptyList<Pair<String, String>>()
    override suspend fun emails() = addresses
    var onWhatsApp = emptyList<app.ultron.assistant.core.phone.AppCall>()
    override suspend fun whatsApp(video: Boolean) = onWhatsApp.filter { ("video" in it.type) == video }
}

fun testContext(): Context = androidx.test.core.app.ApplicationProvider.getApplicationContext()

/** A text field in another app. */
class FakeField(var before: String = "", var after: String = "", override var live: Boolean = true) : TextFields {
    var app = "com.whatsapp"
    var secret = false
    var open = true
    var refuses = false
    val seen = mutableListOf<String>()
    override suspend fun read() = if (!open) FieldResult.None else if (secret) FieldResult.Secret else FieldResult.Open(FieldState(app, before, after))
    override suspend fun change(delete: Int, insert: String): Boolean {
        if (refuses) return false
        before = before.dropLast(delete) + insert
        seen += before + after
        return true
    }
    override fun restart() = Unit
}

class FakeSender(var result: SendCheck = SendCheck.NoField) : Sender {
    var pressed = 0
    override fun check() = result
    override fun press() = true.also { pressed++ }
}

class FakeAlerts(all: List<app.ultron.assistant.core.messages.Alert> = emptyList()) : app.ultron.assistant.core.messages.Alerts {
    override val now = MutableStateFlow(all)
    val replies = mutableListOf<Pair<String, String>>()
    override fun reply(key: String, text: String) = replies.add(key to text)
    override fun dismiss(key: String) { now.value = now.value.filterNot { it.key == key } }
    /** What is held, with the time it is held for. */
    val holding = linkedMapOf<app.ultron.assistant.core.messages.Alert, Long>()
    val opened = mutableListOf<String>(); val marked = mutableListOf<String>()
    /** Apps with a "mark as read" button. */
    var buttons = setOf("com.whatsapp")
    override fun hold(key: String, millis: Long) { now.value.find { it.key == key }?.let { holding[it] = millis; dismiss(key) } }
    override fun held() = holding.keys.toList()
    /** Android brings everything back. */
    fun comeBack() { now.value += holding.keys; holding.clear() }
    override fun markRead(key: String) = now.value.any { it.key == key && it.app in buttons }.also { if (it) marked += key }
    override fun open(key: String) = opened.add(key)
}

class FakeChatMessageDao : ChatMessageDao {
    val saved = MutableStateFlow(emptyList<ChatMessage>())
    override suspend fun add(message: ChatMessage): Long {
        if (saved.value.any { it.app == message.app && it.person == message.person && it.time == message.time && it.text == message.text }) return -1
        val id = saved.value.size + 1L
        saved.value += message.copy(id = id)
        return id
    }
    override fun chat(app: ChatApp, person: String) = saved.map { all -> all.filter { it.app == app && it.person == person } }
    override fun chats() = saved.map { all -> all.groupBy { it.app to it.person }.map { (key, of) -> ChatSummary(key.first, key.second, of.last().text, of.last().time, of.count { it.incoming && !it.read }) } }
    override suspend fun inGroups(since: Long) = saved.value.filter { it.incoming && it.sender != it.person && it.sender.isNotEmpty() && it.time > since }.sortedBy { it.time }
    override suspend fun markRead(app: ChatApp, person: String) { saved.value = saved.value.map { if (it.app == app && it.person == person) it.copy(read = true) else it } }
    override suspend fun delete(app: ChatApp, person: String) { saved.value = saved.value.filterNot { it.app == app && it.person == person } }
}

class FakeSmsBox(val all: Map<String, List<ChatMessage>> = emptyMap()) : SmsBox {
    override suspend fun chats() = all.map { (person, of) -> ChatSummary(ChatApp.SMS, person, of.last().text, of.last().time, of.count { !it.read }) }
    override suspend fun chat(person: String) = all[person].orEmpty()
}

class FakeMessageSender : MessageSender {
    val sent = mutableListOf<Triple<ChatApp, Recipient, String>>()
    var result = SendResult.SENT
    override suspend fun send(app: ChatApp, to: Recipient, text: String) = result.also { sent += Triple(app, to, text) }
    override fun installed(app: ChatApp) = true
}

class NoRecorder : RecorderScreen {
    override fun app(): String? = null
    override fun spots() = emptyList<app.ultron.assistant.core.dictation.Spot>()
    override fun fieldText(): String? = null
    override fun press(spot: app.ultron.assistant.core.dictation.Spot) = false
    override suspend fun holdAndLock(spot: app.ultron.assistant.core.dictation.Spot, locked: () -> Boolean) = false
    override fun open(app: ChatApp, to: Recipient) = false
    override fun inCall() = false
}

class NoScreen : app.ultron.assistant.core.control.Screen {
    override val ready = false
    override fun read(): app.ultron.assistant.core.control.ScreenView? = null
    override fun tap(item: app.ultron.assistant.core.control.ScreenItem) = false
    override fun type(item: app.ultron.assistant.core.control.ScreenItem, text: String) = false
    override fun enter(item: app.ultron.assistant.core.control.ScreenItem) = false
    override suspend fun picture(): ByteArray? = null
}

class FakeWeb(val pages: MutableMap<String, String> = mutableMapOf()) : app.ultron.assistant.core.info.Web {
    val asked = mutableListOf<String>()
    override suspend fun get(address: String): ByteArray {
        asked += address
        return pages.entries.find { address.startsWith(it.key) }?.value?.toByteArray() ?: throw java.io.IOException("No page")
    }
}

class FakeCalendar(vararg events: app.ultron.assistant.core.calendar.CalendarEvent) : app.ultron.assistant.core.calendar.CalendarBox {
    val all = events.toMutableList()
    override suspend fun between(from: java.time.LocalDateTime, to: java.time.LocalDateTime) = all.filter { it.start < to && it.end > from }.sortedBy { it.start }
    override suspend fun add(title: String, start: java.time.LocalDateTime, minutes: Int, allDay: Boolean) =
        all.add(app.ultron.assistant.core.calendar.CalendarEvent(all.size + 100L, title, start, start.plusMinutes(minutes.toLong()), allDay))
    override suspend fun move(event: app.ultron.assistant.core.calendar.CalendarEvent, start: java.time.LocalDateTime) =
        all.remove(event) && all.add(event.copy(start = start, end = start.plus(java.time.Duration.between(event.start, event.end))))
    override suspend fun rename(event: app.ultron.assistant.core.calendar.CalendarEvent, title: String) = all.remove(event) && all.add(event.copy(title = title))
    override suspend fun delete(event: app.ultron.assistant.core.calendar.CalendarEvent) = all.remove(event)
}

/** A camera app with a shutter, a switch button and, while it records, a stop button. */
class FakeCamera : app.ultron.assistant.core.phone.CameraScreen {
    override var ready = true
    var open: Pair<Boolean, Boolean>? = null
    var recording = false
    val pressed = mutableListOf<String>()
    private fun button(name: String, id: String, left: Int) = app.ultron.assistant.core.dictation.Spot(id, name, true, true, left, 1900, left + 100, 2000)
    override fun open(video: Boolean, front: Boolean): Boolean { open = video to front; return true }
    override fun spots() = open?.let { (video, _) -> if (recording) listOf(button("Stop recording", "stop", 500)) else listOf(button(if (video) "Record video" else "Take picture", "normal_center_button", 500), button("Switch to front camera", "switch", 800), button("Photo mode", "mode", 100)) }.orEmpty()
    override fun press(spot: app.ultron.assistant.core.dictation.Spot): Boolean { if (spot !in spots()) return false; pressed += spot.label; if (spot.label == "Record video") recording = true; if (spot.id == "stop") recording = false; return true }
}

class FakeFiles : app.ultron.assistant.core.files.FileFinder {
    var all = listOf<app.ultron.assistant.core.files.FoundFile>()
    val wishes = mutableListOf<app.ultron.assistant.core.files.FileWish>()
    val picked = mutableListOf<Pair<String, String>>()
    override suspend fun find(wish: app.ultron.assistant.core.files.FileWish, most: Int): List<app.ultron.assistant.core.files.FoundFile> { wishes += wish; return all.take(most) }
    override fun folders() = picked
    override fun addFolder(uri: android.net.Uri) { picked += uri.toString() to "Download" }
    override fun removeFolder(uri: String) { picked.removeAll { it.first == uri } }
}

class FakeFileSender : app.ultron.assistant.core.files.FileSender {
    val sent = mutableListOf<Triple<app.ultron.assistant.core.files.FoundFile, ChatApp?, Recipient?>>()
    var result = SENT
    override suspend fun send(file: app.ultron.assistant.core.files.FoundFile, app: ChatApp?, to: Recipient?) = (if (to == null) WAITING else result).also { sent += Triple(file, app, to) }
    private companion object { val SENT = app.ultron.assistant.core.files.FileSent.SENT; val WAITING = app.ultron.assistant.core.files.FileSent.WAITING }
}

class FakePlayers(var playing: app.ultron.assistant.core.music.Playing? = null) : app.ultron.assistant.core.music.Players {
    var likes = 0
    var canLike = true
    override fun like(): Boolean { if (playing == null || !canLike) return false; likes++; return true }
    val pressed = mutableListOf<app.ultron.assistant.core.music.MusicKey>()
    override fun now() = playing
    override fun press(key: app.ultron.assistant.core.music.MusicKey) = playing != null && pressed.add(key)
    override fun search(query: String, app: String?) = false
    /** The buttons that the player shows: id and name. */
    var buttons = emptyList<Pair<String, String>>()
    val chosen = mutableListOf<String>()
    override fun button(which: app.ultron.assistant.core.music.PlayerButton): app.ultron.assistant.core.music.Pressed = when {
        playing == null -> app.ultron.assistant.core.music.Pressed.NO_PLAYER
        else -> which.find(buttons)?.let { chosen += buttons[it].first; app.ultron.assistant.core.music.Pressed.DONE }
            ?: if (which == app.ultron.assistant.core.music.PlayerButton.LIKE && app.ultron.assistant.core.music.PlayerButton.alreadyLiked(buttons)) app.ultron.assistant.core.music.Pressed.ALREADY else app.ultron.assistant.core.music.Pressed.MISSING
    }
}

class FakePictureReader(var words: String = "") : app.ultron.assistant.core.look.PictureReader {
    override suspend fun load(uri: android.net.Uri): ByteArray? = byteArrayOf(1)
    override suspend fun text(picture: ByteArray) = words
}

class FakeTranslator(var result: app.ultron.assistant.core.translate.Translated = app.ultron.assistant.core.translate.Translated.Text("Good morning")) : app.ultron.assistant.core.translate.Translator {
    override suspend fun translate(text: String, from: Language, to: Language) = result
    /** The language of every message, and what was translated from it. */
    var foreign: String? = null
    val asked = mutableListOf<String>()
    override suspend fun language(text: String) = foreign
    override suspend fun translateFrom(text: String, from: String, to: Language, wifiOnly: Boolean) = result.also { asked += text }
}

class FakeHomeNet : app.ultron.assistant.core.hub.HomeNet {
    val pages = mutableMapOf<String, String>()
    var answers = emptyList<String>()
    var datagrams = emptyList<app.ultron.assistant.core.hub.Datagram>()
    var down = false
    val gets = mutableListOf<String>()
    val posts = mutableListOf<Pair<String, String>>()
    val packets = mutableListOf<String>()
    private fun gone(): Nothing = throw app.ultron.assistant.core.hub.HubException(app.ultron.assistant.core.hub.HubProblem.UNREACHABLE)

    override suspend fun http(address: String, token: String?, body: String?, type: String): app.ultron.assistant.core.hub.Reply {
        if (down) gone()
        if (body == null) gets += address else posts += address to body
        val page = pages.entries.sortedByDescending { it.key.length }.find { address.startsWith(it.key) } ?: gone()
        return app.ultron.assistant.core.hub.Reply(200, page.value.toByteArray())
    }
    override suspend fun ask(address: String, token: String, questions: List<String>): List<Any?> =
        if (down) gone() else answers.map { org.json.JSONTokener(it).nextValue() }
    override suspend fun find() = emptyList<app.ultron.assistant.core.hub.Found>()
    override suspend fun listen(ports: List<Int>, millis: Long) = datagrams
    override suspend fun talk(host: String, port: Int, first: ByteArray, next: (ByteArray) -> ByteArray?) {
        if (down) gone()
        var packet: ByteArray? = first
        while (packet != null) {
            packets += packet.joinToString("") { "%02x".format(it) }
            packet = next(ByteArray(40) { 1 })
        }
    }
}

class FakeHearing : app.ultron.assistant.core.offline.HearingEngine {
    val languages = mutableSetOf<Language>()
    /** What was "said" after so many samples. */
    var script = listOf<Pair<Int, String>>()
    override fun has(language: Language) = language in languages
    override suspend fun <T> use(language: Language, block: suspend (app.ultron.assistant.core.offline.Hearing) -> T): T? =
        if (!has(language)) null else block(object : app.ultron.assistant.core.offline.Hearing {
            var samples = 0
            var from = 0
            override fun add(sound: FloatArray) { samples += sound.size }
            override val text get() = script.filter { it.first in from + 1..samples }.joinToString(" ") { it.second }
            override fun finish() = text.also { from = samples }
        })
}

class FakePhoneModel : app.ultron.assistant.core.offline.PhoneModel {
    var opened = 0
    var closed = 0
    var answer = listOf("Hel", "lo")
    var fails = false
    val asked = mutableListOf<List<app.ultron.assistant.core.brain.BrainTurn>>()
    override fun open(file: java.io.File) { if (fails) error("no memory"); opened++ }
    override fun close() { closed++ }
    override fun answer(instructions: String, turns: List<app.ultron.assistant.core.brain.BrainTurn>) = kotlinx.coroutines.flow.flow { asked += turns; answer.forEach { emit(it) } }
}

class FakeRoutineHardware : app.ultron.assistant.core.routine.RoutineHardware {
    val times = mutableMapOf<Long, Long>()
    var placed = listOf<Long>()
    var watching = false
    val told = mutableListOf<Pair<String, String?>>()
    override fun setTime(id: Long, at: Long) { times[id] = at }
    override fun cancelTime(id: Long) { times -= id }
    override fun setPlaces(routines: List<app.ultron.assistant.core.routine.Routine>) { placed = routines.map { it.id } }
    override fun watchPower(on: Boolean) { watching = on }
    override fun tell(routine: app.ultron.assistant.core.routine.Routine, text: String, ask: String?) { told += text to ask }
}

class FakeTransitHardware(var on: Boolean = true) : app.ultron.assistant.core.transit.TransitHardware {
    var check: Pair<Long, Boolean>? = null
    var riding = false
    override fun setCheck(at: Long, last: Boolean) { check = at to last }
    override fun cancelCheck() { check = null }
    override fun startRide() { riding = true }
    override fun stopRide() { riding = false }
    override fun locationOn() = on
}

class FakeAlertBox(var battery: Int? = 80, var quiet: Boolean = false) : app.ultron.assistant.core.routine.AlertBox {
    val shown = mutableListOf<Pair<String, Boolean>>()
    var next = 0L
    var exact = false
    override fun batteryLeft() = battery
    override fun doNotDisturb() = quiet
    val opens = mutableListOf<String?>()
    var place: Pair<Double, Double>? = null
    var call = false
    override fun lastPlace() = place
    override fun inCall() = call
    override fun show(id: String, text: String, sound: Boolean, open: String?) { shown += text to sound; opens += open }
    override fun lookAgain(at: Long, exact: Boolean) { next = at; this.exact = exact }
    override fun stopLooking() { next = 0 }
    val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 5)
    override fun calendarChanges() = changes
}

class FakeOwnerCheck(override var possible: Boolean = true, var yes: Boolean = false) : app.ultron.assistant.core.profile.OwnerCheck { override suspend fun ask() = yes }

/** The "voice" is the first sample of the sound. */
class FakeVoicePrints(override var ready: Boolean = true) : app.ultron.assistant.core.profile.VoicePrints {
    override suspend fun of(sound: List<ShortArray>) = sound.firstOrNull()?.let { if (it[0].toInt() == 0) null else if (it[0] > 0) floatArrayOf(1f, it[0] / 100f) else floatArrayOf(-1f, 1f) }
}

class FakeMetronome : app.ultron.assistant.core.phone.Metronome {
    var plan: app.ultron.assistant.core.phone.Intervals? = null
    override fun train(plan: app.ultron.assistant.core.phone.Intervals): Boolean { this.plan = plan; return true }
    var beats: Int? = null
    override fun start(beats: Int): Boolean { this.beats = beats; return true }
    override fun stop() = (beats != null || plan != null).also { beats = null; plan = null }
}

class FakeEarbuds(var name: String? = null) : app.ultron.assistant.core.phone.Earbuds {
    var rang = 0
    var seen: app.ultron.assistant.core.phone.SeenEarbuds? = null
    override fun connected() = name
    override suspend fun ring() = (name != null).also { rang++ }
    override fun lastSeen() = seen
}

/** A post office in memory. [read] is everything that the real server could see. */
class FakeFriendNet(var online: Boolean = true) : app.ultron.assistant.core.friends.FriendNet {
    val read = mutableListOf<app.ultron.assistant.core.friends.Parcel>()
    var seconds = 1_790_000_000L
    override suspend fun put(box: String, body: String) { if (!online) throw java.io.IOException("offline"); read += app.ultron.assistant.core.friends.Parcel("p${read.size}", seconds, box, body) }
    override suspend fun fetch(boxes: List<String>, since: String): List<app.ultron.assistant.core.friends.Parcel> { if (!online) throw java.io.IOException("offline"); return read.filter { it.box in boxes && it.time >= since.toLong() } }
    override suspend fun listen(boxes: List<String>, since: String, got: suspend (app.ultron.assistant.core.friends.Parcel) -> Unit) = kotlinx.coroutines.awaitCancellation()
}

class FakeFriendHardware(var talk: Boolean = true) : app.ultron.assistant.core.friends.FriendHardware {
    var watch: Pair<Boolean, Boolean>? = null
    override fun mayTalk() = talk
    override fun keepWatch(connected: Boolean, look: Boolean) { watch = connected to look }
}

class FakePhoneHearing(var known: app.ultron.assistant.core.offline.PhoneLanguages? = null) : app.ultron.assistant.core.offline.PhoneHearing {
    val asked = mutableListOf<Language>()
    override suspend fun languages() = known
    override suspend fun download(language: Language) { asked += language }
}

class FakeCallPhone(@Volatile var rings: Boolean = false, var worn: Boolean = false) : app.ultron.assistant.core.calls.CallPhone {
    val done = java.util.Collections.synchronizedList(mutableListOf<String>())
    override fun ringing() = rings
    override fun headphones() = worn
    override fun quieter(off: Boolean) { done += if (off) "silent" else "quiet" }
    override fun loud() { done += "loud" }
    override fun answer(): Boolean { done += "answer"; rings = false; return true }
    override fun decline(): Boolean? { done += "decline"; rings = false; return true }
}

class FakeTones(var own: List<app.ultron.assistant.core.phone.Tone> = emptyList(), var music: List<app.ultron.assistant.core.phone.Tone> = emptyList()) : app.ultron.assistant.core.phone.Tones {
    val done = mutableListOf<String>()
    override suspend fun own(kind: app.ultron.assistant.core.phone.ToneKind) = own
    override suspend fun songs() = music
    override fun mayReadSongs() = true
    override fun mayWrite() = true
    override fun mayWriteContacts() = true
    override suspend fun set(kind: app.ultron.assistant.core.phone.ToneKind, uri: String): Boolean { done += "$kind $uri"; return true }
    override suspend fun setFor(contact: String, uri: String): Boolean { done += "$contact $uri"; return true }
}

class FakeCallHistory(var calls: List<app.ultron.assistant.core.calls.PastCall> = emptyList()) : app.ultron.assistant.core.calls.CallHistory {
    override suspend fun since(millis: Long) = calls.filter { it.at >= millis }.sortedByDescending { it.at }
}

class FakeCloser(var answer: app.ultron.assistant.core.control.Closed = app.ultron.assistant.core.control.Closed.DONE) : app.ultron.assistant.core.control.AppCloser {
    val closed = mutableListOf<String>()
    override suspend fun all() = answer.also { closed += "all" }
    override suspend fun one(names: List<String>) = answer.also { closed += names.first() }
}

/** Keeps what was sent to the watch. */
class FakeWatchNet : app.ultron.assistant.core.watch.WatchNet {
    val sent = mutableListOf<Pair<String, app.ultron.watchlink.ToWatch>>()
    override suspend fun send(node: String, path: String, bytes: ByteArray) { sent += node to checkNotNull(app.ultron.watchlink.ToWatch.read(bytes)) }
}

class FakeSenses(vararg felt: Pair<app.ultron.assistant.core.sense.PhoneSenses.Sense, FloatArray?>) : app.ultron.assistant.core.sense.PhoneSenses {
    private val felt = felt.toMap()
    override fun has(sense: app.ultron.assistant.core.sense.PhoneSenses.Sense) = sense in felt
    override suspend fun feel(sense: app.ultron.assistant.core.sense.PhoneSenses.Sense) = felt[sense]
}
