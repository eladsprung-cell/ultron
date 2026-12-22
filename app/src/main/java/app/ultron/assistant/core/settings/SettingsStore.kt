package app.ultron.assistant.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class SpeechLanguage { AUTO, HEBREW, ENGLISH }

data class UltronSettings(
    val model: String? = null,
    val shareMemories: Boolean = false,
    val speechLanguage: SpeechLanguage = SpeechLanguage.AUTO,
    val silenceSeconds: Int = 3,
    val speakTypedReplies: Boolean = false,
    val interruptByVoice: Boolean = false,
    val speechRate: Float = 1f,
    val robotic: Boolean = false,
    val hebrewVoice: String? = null,
    val englishVoice: String? = null,
) {
    fun voice(language: Language) = if (language == Language.HEBREW) hebrewVoice else englishVoice
}

@Singleton
class SettingsStore @Inject constructor(private val store: DataStore<Preferences>) {
    val settings: Flow<UltronSettings> = store.data.map(::read)

    suspend fun current(): UltronSettings = settings.first()

    suspend fun update(change: (UltronSettings) -> UltronSettings) {
        store.edit { saved ->
            val new = change(read(saved))
            fun put(key: Preferences.Key<String>, value: String?) {
                if (value == null) saved.remove(key) else saved[key] = value
            }
            put(MODEL, new.model)
            put(HEBREW_VOICE, new.hebrewVoice)
            put(ENGLISH_VOICE, new.englishVoice)
            saved[SHARE_MEMORIES] = new.shareMemories
            saved[SPEECH_LANGUAGE] = new.speechLanguage.name
            saved[SILENCE] = new.silenceSeconds
            saved[SPEAK_TYPED] = new.speakTypedReplies
            saved[INTERRUPT] = new.interruptByVoice
            saved[RATE] = new.speechRate
            saved[ROBOTIC] = new.robotic
        }
    }

    private fun read(saved: Preferences): UltronSettings {
        val defaults = UltronSettings()
        return UltronSettings(
            model = saved[MODEL],
            shareMemories = saved[SHARE_MEMORIES] ?: defaults.shareMemories,
            speechLanguage = SpeechLanguage.entries.find { it.name == saved[SPEECH_LANGUAGE] } ?: defaults.speechLanguage,
            silenceSeconds = saved[SILENCE] ?: defaults.silenceSeconds,
            speakTypedReplies = saved[SPEAK_TYPED] ?: defaults.speakTypedReplies,
            interruptByVoice = saved[INTERRUPT] ?: defaults.interruptByVoice,
            speechRate = saved[RATE] ?: defaults.speechRate,
            robotic = saved[ROBOTIC] ?: defaults.robotic,
            hebrewVoice = saved[HEBREW_VOICE],
            englishVoice = saved[ENGLISH_VOICE],
        )
    }

    private companion object {
        val MODEL = stringPreferencesKey("model")
        val SHARE_MEMORIES = booleanPreferencesKey("share_memories")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val SILENCE = intPreferencesKey("silence_seconds")
        val SPEAK_TYPED = booleanPreferencesKey("speak_typed")
        val INTERRUPT = booleanPreferencesKey("interrupt_by_voice")
        val RATE = floatPreferencesKey("speech_rate")
        val ROBOTIC = booleanPreferencesKey("robotic")
        val HEBREW_VOICE = stringPreferencesKey("voice_he")
        val ENGLISH_VOICE = stringPreferencesKey("voice_en")
    }
}
