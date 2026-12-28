package app.ultron.assistant.core.profile

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.data.ChatDao
import app.ultron.assistant.core.data.MemoryDao
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.settings.SettingsStore
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class ProfileKind { OWNER, PERSON, GUEST, KID }

/** [hasVoice] is true after this person agreed and recorded their voice profile. */
data class Profile(val id: Int, val name: String, val kind: ProfileKind, val language: AppLanguage? = null, val hasVoice: Boolean = false)

/** Answers about the user that only read something. Nothing here opens an app, changes, sends or deletes. */
internal val ON_THE_LOCK_SCREEN = setOf(
    "list_read", "list_find", "list_count", "reminder_list", "calendar_read", "calendar_next", "calendar_free", "calendar_find", "where_am_i", "bus_to", "say_again", "home_status", "ip_address",
    "reminder_change", "time_shift", "leave_alert", "ride_alarm", "routine_run", "wake_pause",
)

data class ProfilesState(
    val people: List<Profile> = listOf(Profile(OWNER, "", ProfileKind.OWNER), Profile(GUEST, "", ProfileKind.GUEST)),
    /** Chosen by hand or by a command. */
    val chosen: Int = OWNER,
    /** Recognized by voice, until the app is opened again. */
    val heard: Int? = null,
    val recognize: Boolean = false,
    val kidActions: Set<String> = KID_START,
    val kidApps: Set<String> = emptySet(),
    val kidChat: Boolean = false,
) {
    fun find(id: Int) = people.find { it.id == id }
    val kids get() = find(chosen)?.kind == ProfileKind.KID
    /** A voice never leads out of Kids Mode. */
    val now get() = find(if (kids) chosen else heard ?: chosen) ?: people.first()
}

/** Everything a parent may allow. Nothing that sends, buys, deletes, opens locks or shows adult information is here. */
val KID_CHOICES = listOf(
    "timer_start", "timer_status", "timer_pause", "timer_resume", "timer_add", "timer_change", "alarm_left", "timer_cancel", "stopwatch_start", "stopwatch_stop", "stopwatch_status", "stopwatch_reset", "stopwatch_lap", "counter_add", "counter_read", "counter_reset", "metronome_start", "interval_start", "metronome_stop", "letter_next",
    "flashlight_on", "flashlight_off", "current_time", "current_date", "weather", "air_quality", "battery_status", "volume_up", "volume_down", "volume_set", "volume_mute", "volume_unmute",
    "music_play", "music_pause", "music_next", "music_previous", "translate", "open_camera", "list_add", "list_read", "find_phone", "open_app",
    "calculate", "unit_convert", "price_compare", "price_total", "change_due", "savings_plan", "fuel_need", "time_sum", "coin_flip", "dice_roll", "random_number", "pick_one", "spell_word", "world_time", "days_until", "weekday_of", "hebrew_date", "jewish_holiday", "torah_portion", "moon_phase", "who_are_you", "game_start",
    "country_fact", "country_compare", "capital_of", "general_fact", "element_fact", "month_days", "leap_year", "year_day", "time_here", "compass_read", "level_check", "light_level", "air_pressure", "days_between", "number_write", "joke_tell", "fun_fact", "riddle_tell", "riddle_answer", "small_talk", "kind_word", "emergency_numbers",
    "time_from_now", "time_left", "time_between", "time_difference", "age_exact", "date_part", "average_of", "prime_check", "number_compare", "days_since", "number_work", "factorial_of", "fraction_of", "percent_is", "word_play", "opposite_of", "animal_sound", "fun_pick", "color_pick", "team_split", "country_list", "count_aloud", "alphabet_say",
    "season_left", "shape_area", "card_pick", "city_distance", "sleep_times", "pace_speed", "distance_time", "cooking_weight", "percent_change", "chinese_year", "friday_13", "work_days",
)
/** A child who says "grandpa fainted" must get the number. It is only shown, and a person presses the call button. */
private val KID_ALWAYS = setOf("emergency_dial", "emergency_numbers", "ring_stop", "stop_now", "kids_off", "task_stop", "game_stop", "story_tell", "big_text")
/** What came later stays off until a parent turns it on. */
val KID_START = KID_CHOICES.toSet() - setOf("price_compare", "price_total", "change_due", "savings_plan", "fuel_need", "time_sum", "season_left", "shape_area", "card_pick", "city_distance", "sleep_times", "pace_speed", "distance_time", "cooking_weight", "percent_change", "chinese_year", "friday_13", "work_days", "time_from_now", "time_left", "time_between", "time_difference", "age_exact", "date_part", "average_of", "prime_check", "factorial_of", "fraction_of", "percent_is", "word_play", "opposite_of", "animal_sound", "fun_pick", "color_pick", "team_split", "country_list", "count_aloud", "alphabet_say", "country_fact", "country_compare", "capital_of", "general_fact", "element_fact", "month_days", "leap_year", "year_day", "time_here", "compass_read", "level_check", "light_level", "air_pressure", "days_between", "number_write", "joke_tell", "fun_fact", "riddle_tell", "riddle_answer", "small_talk", "kind_word", "emergency_numbers", "open_app", "open_camera", "list_add", "list_read", "volume_set", "music_play", "find_phone")

/** The people who use this phone. For convenience, not for security: only Kids Mode asks for a fingerprint or PIN. */
@Singleton
class Profiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val current: CurrentProfile,
    private val box: SecretBox,
    private val chats: ChatDao,
    private val memories: MemoryDao,
    private val settings: Lazy<SettingsStore>,
    private val saved: Lazy<SavedItems>,
    private val abilities: Lazy<app.ultron.assistant.core.general.AbilityDao>? = null,
    private val unable: Lazy<app.ultron.assistant.core.general.UnableDao>? = null,
    private val phrases: Lazy<app.ultron.assistant.core.command.PhraseDao>? = null,
    private val deeds: Lazy<app.ultron.assistant.core.mind.DeedDao>? = null,
    private val habits: Lazy<app.ultron.assistant.core.mind.HabitDao>? = null,
    private val styles: Lazy<app.ultron.assistant.core.mind.StyleDao>? = null,
    private val notes: Lazy<app.ultron.assistant.core.notes.NoteDao>? = null,
    private val ifThens: Lazy<app.ultron.assistant.core.routine.IfThenDao>? = null,
    private val traits: Lazy<app.ultron.assistant.core.mind.TraitDao>? = null,
    private val happenings: Lazy<app.ultron.assistant.core.mind.HappeningDao>? = null,
) : Gate {
    private val file = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
    /** Voice profiles are kept encrypted. */
    private val voices = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(file.getString("state", null)?.let { runCatching { read(JSONObject(it)) }.getOrNull() } ?: ProfilesState())
    val state: StateFlow<ProfilesState> = mutable

    init { current.id.value = mutable.value.now.id }

    override val kids get() = mutable.value.kids
    override val kidsChat get() = mutable.value.kidChat
    override fun blocks(id: String) = kids && id !in KID_ALWAYS && !(id in mutable.value.kidActions && id in KID_CHOICES)
    override suspend fun openWhileLocked(id: String) = when {
        kids -> false
        id == "call_contact" -> mutable.value.now.kind != ProfileKind.GUEST && settings.get().current().lockedCalls
        else -> id in ON_THE_LOCK_SCREEN && settings.get().current().lockedPersonal
    }
    override fun blocksApp(packageName: String) = kids && packageName !in mutable.value.kidApps

    fun change(change: (ProfilesState) -> ProfilesState) {
        val new = change(mutable.value)
        file.edit(commit = true) { putString("state", write(new).toString()) }
        mutable.value = new
        current.id.value = new.now.id
    }

    /** An unnamed profile is "me" or "guest" in both languages. */
    fun find(name: String): Profile? = NameMatcher.find(name, state.value.people.filter { it.kind != ProfileKind.KID }) { names(it) }.firstOrNull()

    private fun names(profile: Profile) = listOf(profile.name).filter { it.isNotEmpty() } + when (profile.kind) {
        ProfileKind.OWNER -> listOf("me", "my", "mine", "owner", "אני", "שלי", "הראשי")
        ProfileKind.GUEST -> listOf("guest", "אורח", "אורחת", "אורחים")
        else -> emptyList()
    }

    fun add(name: String, kind: ProfileKind = ProfileKind.PERSON): Profile {
        val profile = Profile((state.value.people.maxOf { it.id } + 1).coerceAtLeast(OWNER + 1), name.trim(), kind)
        change { it.copy(people = it.people + profile) }
        return profile
    }

    /** Leaving a child's profile is allowed only after Android checked the fingerprint or PIN. The caller does that. */
    suspend fun choose(id: Int, language: AppLanguage? = null) {
        val before = state.value.find(state.value.chosen)
        val after = state.value.find(id) ?: return
        change { old -> old.copy(chosen = id, heard = null, people = old.people.map { if (it.id == before?.id && language != null) it.copy(language = language) else it }) }
        if (before?.kind == ProfileKind.GUEST && id != GUEST) forgetGuest()
        // A child has no settings, so Kids Mode stays in the language it was started in.
        after.language?.takeIf { language != null && it != language && after.kind != ProfileKind.KID }?.apply()
    }

    /** Called with every sentence after the wake word, when recognition is on. Null means "not sure". */
    fun heard(id: Int?) { if (!kids) change { it.copy(heard = id ?: GUEST) } }

    /** Someone holds the phone in their hands, so the chosen profile counts again. */
    suspend fun appOpened() {
        val guest = state.value.heard == GUEST && state.value.chosen != GUEST
        if (state.value.heard != null) change { it.copy(heard = null) }
        if (guest) forgetGuest()
    }

    /** A guest leaves nothing behind. */
    private suspend fun forgetGuest() { app.ultron.assistant.core.brain.KeptAnswers.forget(context, GUEST); chats.deleteProfile(GUEST); memories.deleteProfile(GUEST); saved.get().deleteProfile(GUEST); abilities?.get()?.deleteProfile(GUEST); unable?.get()?.deleteProfile(GUEST); phrases?.get()?.let { it.deleteShortcuts(GUEST); it.deleteAllMissed(GUEST) }; deeds?.get()?.deleteProfile(GUEST); notes?.get()?.deleteProfile(GUEST) }

    suspend fun delete(id: Int) {
        if (id == OWNER || id == GUEST) return
        if (state.value.chosen == id) choose(OWNER)
        change { old -> old.copy(people = old.people.filter { it.id != id }, heard = old.heard.takeIf { it != id }) }
        keepVoice(id, null)
        chats.deleteProfile(id)
        memories.deleteProfile(id)
        saved.get().deleteProfile(id)
        abilities?.get()?.deleteProfile(id)
        unable?.get()?.deleteProfile(id)
        phrases?.get()?.let { it.deleteShortcuts(id); it.deleteAllMissed(id) }
        deeds?.get()?.deleteProfile(id)
        habits?.get()?.deleteProfile(id)
        happenings?.get()?.deleteProfile(id)
        traits?.get()?.deleteProfile(id)
        ifThens?.get()?.deleteProfile(id)
        styles?.get()?.deleteProfile(id)
        notes?.get()?.deleteProfile(id)
        app.ultron.assistant.core.brain.KeptAnswers.forget(context, id)
        settings.get().forget(id)
    }

    fun keepVoice(id: Int, print: FloatArray?) {
        voices.edit(commit = true) { if (print == null) remove("voice_$id") else putString("voice_$id", box.seal(print.joinToString(","))) }
        change { old -> old.copy(people = old.people.map { if (it.id == id) it.copy(hasVoice = print != null) else it }, recognize = old.recognize && old.people.any { (it.id != id || print != null) && (it.hasVoice || it.id == id) }) }
    }

    fun voice(id: Int): FloatArray? = voices.getString("voice_$id", null)?.let(box::open)?.split(',')?.map { it.toFloat() }?.toFloatArray()

    companion object {
        /** Also used by the backup. It has no voice profiles. */
        fun write(state: ProfilesState): JSONObject = JSONObject()
            .put("people", JSONArray(state.people.map { p -> JSONObject().put("id", p.id).put("name", p.name).put("kind", p.kind.name).put("language", p.language?.name).put("voice", p.hasVoice) }))
            .put("chosen", state.chosen).put("heard", state.heard).put("recognize", state.recognize)
            .put("kidActions", JSONArray(state.kidActions)).put("kidApps", JSONArray(state.kidApps)).put("kidChat", state.kidChat)

        fun read(json: JSONObject): ProfilesState {
            fun texts(name: String) = json.optJSONArray(name)?.let { list -> List(list.length()) { list.getString(it) } }?.toSet()
            val people = json.getJSONArray("people").let { list -> List(list.length()) { list.getJSONObject(it) } }.map { p ->
                Profile(p.getInt("id"), p.getString("name"), ProfileKind.valueOf(p.getString("kind")), AppLanguage.entries.find { it.name == p.optString("language") }, p.optBoolean("voice"))
            }
            return ProfilesState(
                people, json.optInt("chosen", OWNER), if (json.isNull("heard")) null else json.optInt("heard"), json.optBoolean("recognize"),
                texts("kidActions") ?: KID_START, texts("kidApps").orEmpty(), json.optBoolean("kidChat"),
            )
        }
    }
}
