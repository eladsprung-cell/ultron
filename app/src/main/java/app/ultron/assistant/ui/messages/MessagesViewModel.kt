package app.ultron.assistant.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatMessageDao
import app.ultron.assistant.core.messages.ChatSummary
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.SmsBox
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The chat that is open. [number] is unknown for people who are not in the contacts. */
data class OpenChat(val app: ChatApp, val person: String, val number: String?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val saved: ChatMessageDao,
    private val style: app.ultron.assistant.core.mind.WritingStyle,
    private val sms: SmsBox,
    private val contacts: Contacts,
    private val registry: ActionRegistry,
    private val texts: SpokenTexts,
    private val device: DeviceState,
    private val sender: MessageSender,
    private val ears: SpeechToText,
    private val settings: SettingsStore,
    private val replies: app.ultron.assistant.core.messages.Replies,
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    val open = MutableStateFlow<OpenChat?>(null)
    val query = MutableStateFlow("")
    val draft = MutableStateFlow("")
    val notice = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val listening = MutableStateFlow(false)
    /** Several numbers of one person. */
    val choice = MutableStateFlow<ActionResult.ChoiceRequired?>(null)
    private var ear: Job? = null

    val chats: StateFlow<List<ChatSummary>> = combine(saved.chats(), refresh.flatMapLatest { flow { emit(emptyList()); emit(sms.chats()) } }) { others, texts ->
        (others + texts.filterNot { MessageFilter.isPrivate("", it.person, it.text) }).sortedByDescending { it.time }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val people: StateFlow<List<ContactNumber>> = query.flatMapLatest { text ->
        flow { emit(if (text.isBlank() || !device.isGranted(AppPermission.CONTACTS)) emptyList() else contacts.find(text).take(8)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val messages: StateFlow<List<ChatMessage>> = combine(open, refresh) { chat, _ -> chat }.flatMapLatest { chat ->
        when (chat?.app) {
            null -> flowOf(emptyList())
            ChatApp.SMS -> flow { emit(sms.chat(chat.person).filterNot { MessageFilter.hasCode(it.text) || MessageFilter.isBank("", chat.person, it.text) }) }
            else -> saved.chat(chat.app, chat.person)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Short answers to the last message, for the buttons above the text box. A press only fills the box. */
    val ideas: StateFlow<List<String>> = messages.map { all ->
        val last = all.lastOrNull(); val app = open.value?.app?.packages?.firstOrNull()
        if (last == null || app == null || !last.incoming || last.person != open.value?.person || !replies.allowed(app, last.person)) emptyList() else replies.ideas(app, last.text, ask = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Puts an answer that was pressed in a notification into its chat. Only the screen that is visible may call it: Android keeps older copies of this tab. */
    suspend fun takeFilled(): Unit = replies.filled.collect { wish -> if (wish != null) { show(OpenChat(wish.app, wish.person, null)); draft.value = wish.text; replies.filled.value = null } }

    fun missing() = listOf(AppPermission.CONTACTS, AppPermission.NOTIFICATION_ACCESS, AppPermission.SMS, AppPermission.ACCESSIBILITY).filterNot(device::isGranted)
    fun installed(app: ChatApp) = sender.installed(app)
    fun refresh() { refresh.value++ }

    fun show(chat: OpenChat?) {
        stopListening()
        draft.value = ""
        notice.value = null
        open.value = chat
        query.value = ""
        if (chat != null && chat.app != ChatApp.SMS) viewModelScope.launch { saved.markRead(chat.app, chat.person) }
        if (chat != null && chat.number == null) viewModelScope.launch {
            val number = if (device.isGranted(AppPermission.CONTACTS)) contacts.all().filter { it.name == chat.person }.singleOrNull()?.number else null
            if (number != null && open.value == chat) open.value = chat.copy(number = number)
        }
    }

    fun deleteChat() {
        val chat = open.value ?: return
        viewModelScope.launch {
            saved.delete(chat.app, chat.person)
            show(null)
        }
    }

    private fun values(chat: OpenChat) = buildMap<String, Any> {
        put("contact", chat.person)
        put("app", chat.app.english)
        chat.number?.let { put("number", it) }
        put("in_chat", true)
    }

    /** The user typed or dictated in this chat and pressed Send, so there is no second question. */
    fun send() {
        val chat = open.value ?: return
        val text = draft.value.trim()
        if (text.isEmpty() || busy.value) return
        run(ActionCall("message_send", values(chat) + ("message" to text))) { draft.value = ""; viewModelScope.launch { style.wrote(text) } }
    }

    fun record() { open.value?.let { run(ActionCall("voice_note_send", values(it))) {} } }

    fun choose(option: Int?) {
        val pending = choice.value?.pending ?: return
        choice.value = null
        if (option == null) return
        viewModelScope.launch { finish(registry.choose(pending, pending.options[option])) { draft.value = "" } }
    }

    private fun run(call: ActionCall, onDone: () -> Unit) {
        busy.value = true
        notice.value = null
        viewModelScope.launch { try { finish(registry.run(call.id, call.arguments, byUser = true), onDone) } finally { busy.value = false } }
    }

    private suspend fun finish(result: ActionResult, onDone: () -> Unit) {
        when (result) {
            is ActionResult.ChoiceRequired -> { choice.value = result; return }
            is ActionResult.Done -> onDone()
            // A person with several numbers was chosen by the user's own tap.
            is ActionResult.ConfirmationRequired -> { finish(registry.confirm(result.pending), onDone); return }
            else -> Unit
        }
        notice.value = texts.result(result, texts.screenLanguage)
        refresh()
    }

    fun dictate() {
        if (listening.value) return stopListening()
        listening.value = true
        ear = viewModelScope.launch {
            try {
                val now = settings.current()
                val before = draft.value.trim()
                fun joined(more: String) = listOf(before, more).filter { it.isNotEmpty() }.joinToString(" ")
                ears.listen(ListenOptions(now.speechLanguage, texts.screenLanguage, now.silenceSeconds)).collect { event ->
                    when (event) {
                        is SpeechEvent.Partial -> draft.value = joined(event.text)
                        is SpeechEvent.Final -> draft.value = joined(event.text)
                        is SpeechEvent.Failed -> notice.value = null
                        SpeechEvent.Ready, SpeechEvent.Cancelled -> Unit
                    }
                }
            } finally {
                listening.value = false
            }
        }
    }

    private fun stopListening() { ear?.cancel() }
}
