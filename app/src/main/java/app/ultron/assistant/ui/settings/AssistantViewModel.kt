package app.ultron.assistant.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainModel
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.VoiceOption
import app.ultron.assistant.core.speech.VoiceStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KeyUi(
    val testing: Boolean = false,
    val works: Boolean = false,
    val error: BrainError? = null,
    val models: List<BrainModel>? = null,
)

data class VoicesUi(val status: VoiceStatus, val options: List<VoiceOption>)

/** Settings of the cloud brain, the voice and the memory. */
@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val store: SettingsStore,
    private val keys: ApiKeyStore,
    private val brain: Brain,
    private val speaker: Speaker,
    private val memoryRepository: MemoryRepository,
    private val kept: app.ultron.assistant.core.brain.KeptAnswers? = null,
) : ViewModel() {
    fun clearAnswers() = viewModelScope.launch { kept?.clear() }

    val settings: StateFlow<UltronSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val hasKey: StateFlow<Boolean> = keys.hasKey
    val memories: StateFlow<List<Memory>> =
        memoryRepository.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mutableKey = MutableStateFlow(KeyUi())
    val key: StateFlow<KeyUi> = mutableKey
    private val mutableVoices = MutableStateFlow(emptyMap<Language, VoicesUi>())
    val voices: StateFlow<Map<Language, VoicesUi>> = mutableVoices

    fun change(change: (UltronSettings) -> UltronSettings) {
        viewModelScope.launch { store.update(change) }
    }

    fun saveKey(key: String) = checkKey {
        keys.save(key.trim())
        // A model chosen for another key may not exist for this one.
        store.update { it.copy(model = null) }
        brain.test(key.trim())
    }

    fun testKey() = checkKey { brain.test(keys.read() ?: throw BrainException(BrainError.NO_KEY)) }

    fun deleteKey() {
        viewModelScope.launch {
            keys.delete()
            store.update { it.copy(model = null) }
            mutableKey.value = KeyUi()
        }
    }

    fun loadModels() = checkKey { mutableKey.update { it.copy(models = brain.models()) } }

    private fun checkKey(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableKey.update { it.copy(testing = true, works = false, error = null) }
            val error = try {
                block()
                null
            } catch (e: BrainException) {
                e.error
            }
            mutableKey.update { it.copy(testing = false, works = error == null, error = error) }
        }
    }

    fun loadVoices() {
        viewModelScope.launch {
            mutableVoices.value = Language.entries.associateWith { VoicesUi(speaker.status(it), speaker.voices(it)) }
        }
    }

    fun chooseVoice(language: Language, name: String?, sample: String) {
        viewModelScope.launch {
            store.update { if (language == Language.HEBREW) it.copy(hebrewVoice = name) else it.copy(englishVoice = name) }
            speaker.stop()
            speaker.say(sample)
        }
    }

    fun saySample(vararg samples: String) {
        speaker.stop()
        samples.forEach(speaker::say)
    }

    fun saveMemory(memory: Memory?, text: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(if (memory == null) memoryRepository.remember(text) else memoryRepository.edit(memory.id, text))
        }
    }

    fun forget(memory: Memory) {
        viewModelScope.launch { memoryRepository.forget(memory.id) }
    }
}
