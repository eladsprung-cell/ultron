package app.ultron.assistant.core.persona

import app.ultron.assistant.core.settings.UltronSettings
import org.json.JSONException
import org.json.JSONObject

/** How one personality sounds. A voice of null is the one that the user chose for the language. */
data class PersonaVoice(val hebrew: String? = null, val english: String? = null, val pitch: Float = 1f, val rate: Float = 1f, val robotic: Boolean = false, val echo: Boolean = false, val deep: Boolean = false)

object PersonaVoices {
    /** The built-in ones already differ in pitch and speed ([Personality.pitch]). The villain also gets a deep voice with an echo. */
    private fun ready(key: String) = if (key == Personality.VILLAIN.name) PersonaVoice(echo = true, deep = true) else PersonaVoice()

    fun key(settings: UltronSettings) = settings.ownPersona?.let { "own:$it" } ?: settings.personality.name

    fun of(settings: UltronSettings, key: String = key(settings)): PersonaVoice = read(settings.personaVoiceMap)[key] ?: ready(key)
    fun isOwn(settings: UltronSettings) = key(settings) in read(settings.personaVoiceMap)

    /** The settings that the speaker follows, with the voice of the personality in place of the general one. */
    fun dress(settings: UltronSettings): UltronSettings {
        if (!settings.personaVoices) return settings
        val key = key(settings)
        val saved = read(settings.personaVoiceMap)[key]
        if (saved == null) return ready(key).let { settings.copy(voiceEcho = settings.voiceEcho || it.echo, voiceDeep = settings.voiceDeep || it.deep) }
        return settings.copy(hebrewVoice = saved.hebrew ?: settings.hebrewVoice, englishVoice = saved.english ?: settings.englishVoice, voicePitch = saved.pitch, speechRate = saved.rate, robotic = saved.robotic, voiceEcho = saved.echo, voiceDeep = saved.deep)
    }

    /** Keeps the voice settings of now for the personality of now. */
    fun keep(settings: UltronSettings): UltronSettings = settings.copy(personaVoiceMap = write(read(settings.personaVoiceMap) + (key(settings) to PersonaVoice(
        settings.hebrewVoice, settings.englishVoice, settings.voicePitch, settings.speechRate, settings.robotic, settings.voiceEcho, settings.voiceDeep,
    ))))
    fun forget(settings: UltronSettings): UltronSettings = settings.copy(personaVoiceMap = write(read(settings.personaVoiceMap) - key(settings)))

    fun read(text: String): Map<String, PersonaVoice> = if (text.isBlank()) emptyMap() else try {
        val all = JSONObject(text)
        all.keys().asSequence().take(20).associateWith { key ->
            val one = all.getJSONObject(key)
            fun number(name: String) = one.optDouble(name, 1.0).toFloat().takeIf(Float::isFinite)?.coerceIn(0.4f, 2.5f) ?: 1f
            PersonaVoice(one.optString("he").ifEmpty { null }, one.optString("en").ifEmpty { null }, number("pitch"), number("rate"), one.optBoolean("robotic"), one.optBoolean("echo"), one.optBoolean("deep"))
        }
    } catch (_: JSONException) { emptyMap() }

    private fun write(all: Map<String, PersonaVoice>) = JSONObject().apply {
        all.forEach { (key, it) -> put(key, JSONObject().put("he", it.hebrew.orEmpty()).put("en", it.english.orEmpty()).put("pitch", it.pitch.toDouble()).put("rate", it.rate.toDouble()).put("robotic", it.robotic).put("echo", it.echo).put("deep", it.deep)) }
    }.toString()
}
