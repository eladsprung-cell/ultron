package app.ultron.assistant.core.handy

import android.content.Context
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.command.examples
import app.ultron.assistant.core.mind.Mind
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Once a day, one thing to say that this person did not use in the last 30 days. */
@Singleton
class DailyTip @Inject constructor(@ApplicationContext context: Context, private val settings: SettingsStore, private val registry: ActionRegistry, private val commands: CommandEngine, private val mind: Mind, private val device: DeviceState, private val profile: CurrentProfile) {
    private val file = context.getSharedPreferences("tips", Context.MODE_PRIVATE)

    /** Null when there is none today. The caller has checked that it is a good moment. */
    suspend fun next(time: LocalDateTime): LocalizedText? {
        val set = settings.current()
        val today = time.toLocalDate().toEpochDay()
        val day = "day-${profile.id.value}"; val told = "told-${profile.id.value}"
        if (!set.dailyTip || time.hour !in 10..20 || file.getLong(day, 0) == today) return null
        val used = mind.deeds.first().map { it.action }.toSet()
        val before = file.getStringSet(told, emptySet()).orEmpty()
        val found = CHOICES.filter { it !in used && it !in before }.firstNotNullOfOrNull { id ->
            // Without its permission a feature is off for a reason, and that is explained elsewhere.
            registry.find(id)?.takeIf { action -> action.requiredPermissions.all(device::isGranted) }?.let { action ->
                val said = Language.entries.associateWith { commands.examples(id, it).firstOrNull() }
                val hebrew = said[Language.HEBREW]; val english = said[Language.ENGLISH]
                if (hebrew == null || english == null) null else id to LocalizedText(hebrew, english)
            }
        }
        file.edit().putLong(day, today).apply()
        val (id, say) = found ?: return null
        file.edit().putStringSet(told, before + id).apply()
        return when (set.personality) {
            Personality.SERIOUS -> LocalizedText("טיפ: אפשר לומר לי \"${say.hebrew}\".", "Tip: you can say \"${say.english}\".")
            Personality.SARCASTIC -> LocalizedText("יש לי כישרון שעוד לא ניצלת: \"${say.hebrew}\".", "I have a talent you have not used yet: \"${say.english}\".")
            Personality.VILLAIN -> LocalizedText("כוח סודי נחשף. אומרים: \"${say.hebrew}\".", "A secret power is revealed. Say: \"${say.english}\".")
        }
    }

    internal companion object {
        /** Works without turning on anything in Smart extras: what is off there is off on purpose. */
        val CHOICES = listOf(
            "timer_start", "flashlight_on", "list_add", "reminder_set", "weather", "briefing", "saved_find", "calculate", "unit_convert", "currency", "translate", "find_phone", "parking_save", "world_time", "days_until", "sun_times", "coin_flip",
            "bill_split", "percent_of", "routine_create", "shortcut_create", "news", "stopwatch_start", "recording_start", "messages_missed", "calendar_next", "calendar_free", "battery_status", "storage_status", "open_app", "volume_set", "brightness_set",
            "quiet_hours", "ringer_mode", "music_like", "music_status", "bus_next", "train_next", "maps_navigate", "where_am_i", "hebrew_date", "jewish_holiday", "moon_phase", "spell_word", "random_number", "pick_one", "game_start", "talk_topics",
            "clipboard_copy", "take_screenshot", "speech_rate", "voice_effect", "personality_set", "find_earbuds", "tip_amount", "discount_price", "dictation_start", "listen_longer",
        )
    }
}
