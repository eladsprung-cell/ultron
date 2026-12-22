package app.ultron.assistant

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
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
    override fun search(pattern: String): Flow<List<Conversation>> = conversations
}

class FakeMemoryDao : MemoryDao {
    private val saved = MutableStateFlow(emptyList<Memory>())
    override suspend fun add(memory: Memory): Long {
        val id = (saved.value.maxOfOrNull { it.id } ?: 0) + 1
        saved.value = listOf(memory.copy(id = id)) + saved.value
        return id
    }
    override fun all() = saved
    override suspend fun allNow() = saved.value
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
}

fun testContext(): Context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
