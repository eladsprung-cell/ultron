package app.ultron.assistant.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatRepository
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.data.Conversation
import app.ultron.assistant.core.data.Message
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val engine: ChatEngine,
    private val chats: ChatRepository,
    settings: app.ultron.assistant.core.settings.SettingsStore,
    val desk: HudDesk,
    scheduler: app.ultron.assistant.core.schedule.Scheduler,
    private val wake: app.ultron.assistant.core.wake.Wake,
) : ViewModel() {
    /** The permanent notification is there, and the user was not told yet how to remove it. */
    val notificationAdvice = kotlinx.coroutines.flow.combine(wake.shown, wake.adviceClosed) { shown, closed -> shown && !closed }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    fun closeAdvice() = wake.closeAdvice()
    val state: StateFlow<ChatState> = engine.state
    val speaking: StateFlow<Boolean> = engine.speaking
    val spoken get() = engine.spoken
    /** Whether the camera button is there. */
    val looks = settings.settings.map { it.askPictures }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val timers = scheduler.items.map { all -> all.filter { it.kind == app.ultron.assistant.core.schedule.Kind.TIMER } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The dashboard instead of the greeting. */
    val hud = settings.settings.map { it.hudOn }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val messages: StateFlow<List<Message>> = engine.state.map { it.conversationId }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chats.messages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val query = MutableStateFlow("")
    val history: StateFlow<List<Conversation>> = query.flatMapLatest(chats::search)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun send(text: String) = engine.send(text)
    fun listen() = engine.listen()
    fun stop() = engine.stop()
    fun retry() = engine.retry()
    fun fetchHearing(language: app.ultron.assistant.core.speech.Language) = engine.fetchHearing(language)
    fun search() = engine.searchInstead()
    val canSearch get() = engine.canSearch
    fun answerQuestion(option: Int?) = engine.answerQuestion(option)
    fun open(conversationId: Long?) = engine.open(conversationId)
    fun clearNotices() = engine.clearNotices()
    fun delete(conversationId: Long) {
        viewModelScope.launch { engine.delete(conversationId) }
    }
}
