package app.ultron.assistant.core.routine

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.nextTime
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Speaker
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [steps] are ordinary commands, one in a line, in the user's own words. They are understood again each time. */
@Entity
data class Routine(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val trigger: String, val steps: String, val enabled: Boolean = true) {
    val on: Trigger get() = Trigger.from(trigger)
    val commands get() = steps.lines().filter { it.isNotBlank() }
}

@Entity(foreignKeys = [ForeignKey(Routine::class, ["id"], ["routine"], onDelete = ForeignKey.CASCADE)], indices = [Index("routine")])
data class RoutineRun(@PrimaryKey(autoGenerate = true) val id: Long = 0, val routine: Long, val at: Long, val ok: Boolean, val text: String)

@Dao
interface RoutineDao {
    @Insert suspend fun add(routine: Routine): Long
    @Update suspend fun update(routine: Routine)
    @Query("SELECT * FROM Routine ORDER BY id") fun all(): Flow<List<Routine>>
    @Query("SELECT * FROM Routine ORDER BY id") suspend fun allNow(): List<Routine>
    @Query("SELECT * FROM Routine WHERE id = :id") suspend fun find(id: Long): Routine?
    @Query("DELETE FROM Routine WHERE id = :id") suspend fun delete(id: Long)
    @Insert suspend fun add(run: RoutineRun): Long
    @Query("SELECT * FROM RoutineRun ORDER BY id DESC LIMIT 200") fun runs(): Flow<List<RoutineRun>>
    @Query("DELETE FROM RoutineRun WHERE id NOT IN (SELECT id FROM RoutineRun ORDER BY id DESC LIMIT 200)") suspend fun tidy()
}

/** The parts of Android that start routines. */
interface RoutineHardware {
    fun setTime(id: Long, at: Long)
    fun cancelTime(id: Long)
    /** All places at once. Older ones are forgotten. */
    fun setPlaces(routines: List<Routine>)
    /** Charging and battery level arrive only while a part of Ultron stays open. */
    fun watchPower(on: Boolean)
    /** Tells the user what happened. [ask] is a command that waits for their yes. */
    fun tell(routine: Routine, text: String, ask: String?)
}

/** Actions that a routine may only prepare, even when they need no question while the user is there. */
private val ASK_FIRST = Regex("_(cancel|cancel_all|delete|clear|remove|dismiss|forget)$")

/** Actions that make no sense, or are not safe, when nobody is there. */
private val NOT_IN_ROUTINES = Regex("^(download_open$|downloads_show$|number_who$|story_tell$|answers_forget$|message_schedule$|messages_scheduled$|screen_call$|alarm_first_meeting|chat_mutes$|outside_note_|song_find$|message_translate$|sleep_hours_open$|promise_remind$|page_|snippet_|stickers_open$|usual_app_set$|bored$|gift_ideas$|later_|app_back$|app_next$|did_you_mean$|date_|call_me|help_about$|talk_back$|stay_awake_|text_fix|call_decline_text$|location_send$|events_add$|sleep_timer_|pair_|screen_record|note_|who_|diary_|reminder_done$|reminder_evening$|day_plan|history_|call_speaker$|call_mute$|call_hold$|call_add$|name_say$|routine_|if_then_|kids_|profile_|app_task$|teach_|taught_open$|screen_tap$|screen_type$|numbers_|dictation_|send_text$|backup_|feedback|place_|ability_create$|ability_open$|ability_delete$|unable_|cannot_do$|shortcut_|not_meant$|call_decline$|setting_find$)")

@Singleton
class Routines @Inject constructor(
    private val dao: RoutineDao,
    private val hardware: RoutineHardware,
    private val commands: CommandEngine,
    private val registry: Provider<ActionRegistry>,
    private val speaker: Speaker,
    private val texts: SpokenTexts,
    private val now: Now,
    private val shabbat: app.ultron.assistant.core.handy.ShabbatMode? = null,
    private val rules: dagger.Lazy<IfThens>? = null,
) {
    val all: Flow<List<Routine>> = dao.all()
    val runs: Flow<List<RoutineRun>> = dao.runs()
    private val lock = Mutex()

    suspend fun allNow() = dao.allNow()
    /** A number below zero is an if-then rule. */
    suspend fun find(id: Long) = if (id < 0) rules?.get()?.find(id) else dao.find(id)
    suspend fun find(name: String): List<Routine> = NameMatcher.find(name, dao.allNow()) { listOf(it.name) + it.commands }

    /** The first line that is not a command a routine can do, or null when all of them are fine. */
    fun wrongLine(steps: List<String>): String? = steps.firstOrNull { line -> commands.parse(line).let { calls -> calls.isEmpty() || calls.any { NOT_IN_ROUTINES.containsMatchIn(it.id) } } }

    /** "Turn on the flashlight and read the news" becomes two lines. */
    fun split(text: String): List<String> = commands.parse(text).map { it.said.ifEmpty { text } }.distinct()

    suspend fun save(routine: Routine): Long {
        val id = if (routine.id == 0L) dao.add(routine) else routine.id.also { dao.update(routine) }
        arm()
        return id
    }

    suspend fun enable(routine: Routine, on: Boolean) { dao.update(routine.copy(enabled = on)); arm() }
    suspend fun delete(id: Long) { hardware.cancelTime(id); dao.delete(id); arm() }

    /** Sets everything in Android again: after a change, a restart, an update or a new time zone. */
    suspend fun arm() = lock.withLock {
        val routines = dao.allNow()
        routines.forEach { routine ->
            val trigger = routine.on
            val next = trigger.time?.takeIf { routine.enabled && trigger.kind == TriggerKind.TIME }?.let { nextTime(localNow().toLocalDate().atTime(it), trigger.days, localNow()) }
            if (next == null) hardware.cancelTime(routine.id) else hardware.setTime(routine.id, next.toMillis())
        }
        rules?.get()?.times()?.forEach { (id, at) -> hardware.setTime(id, at) }
        val on = routines.filter { it.enabled } + rules?.get()?.asRoutines().orEmpty()
        hardware.setPlaces(on.filter { it.on.kind == TriggerKind.ARRIVE || it.on.kind == TriggerKind.LEAVE })
        hardware.watchPower(on.any { it.on.kind in setOf(TriggerKind.CHARGING, TriggerKind.UNPLUGGED, TriggerKind.BATTERY) })
    }

    private fun localNow(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())

    /** Enabled routines for something that just happened. */
    suspend fun waitingFor(kind: TriggerKind, fits: (Trigger) -> Boolean = { true }) = (dao.allNow() + rules?.get()?.asRoutines().orEmpty()).filter { it.enabled && it.on.kind == kind && fits(it.on) }

    /** Runs every step, also when one of them fails. What needs a yes is only prepared, and waits for the user. */
    suspend fun run(routine: Routine, speak: Boolean = true): RoutineRun {
        if (routine.id >= 0) return perform(routine, speak)
        rules?.get()?.fire(routine)
        return RoutineRun(routine = routine.id, at = now.millis(), ok = true, text = "")
    }

    /** Its moment came. What was only for once is gone afterwards. */
    suspend fun happened(routine: Routine) {
        run(routine)
        if (routine.id >= 0 && routine.on.once) delete(routine.id)
    }

    /** "Remind me to call mom", without a time: only something else can say when. */
    fun onlyReminds(steps: List<String>) = steps.isNotEmpty() && steps.all { line -> commands.parse(line).let { calls -> calls.isNotEmpty() && calls.all { it.isOpenReminder } } }

    internal suspend fun perform(routine: Routine, speak: Boolean = true): RoutineRun = kotlinx.coroutines.withContext(
        if (routine.id < 0) kotlin.coroutines.EmptyCoroutineContext
        else app.ultron.assistant.core.mind.Because(LocalizedText("השגרה \"${routine.name}\" עשתה את זה. משנים או מכבים אותה בהגדרות > שגרות.", "The routine \"${routine.name}\" did this. Change it or turn it off in Settings > Routines.")),
    ) { steps(routine, speak) }

    private suspend fun steps(routine: Routine, speak: Boolean): RoutineRun {
        // On Shabbat it still does what the user asked for, silently.
        val speak = speak && shabbat?.active() != true
        val lines = mutableListOf<String>()
        var ok = true
        val actions = registry.get()
        for (line in routine.commands) {
            val language = Language.dominant(line) ?: texts.screenLanguage
            val calls = commands.think { parse(line) }
            if (calls.isEmpty()) { ok = false; lines += "$line: ${NotClear.inLanguage(language)}" }
            for (said in calls) {
                // The moment of the routine is the time of the reminder.
                val call = if (said.isOpenReminder) ActionCall(said.id, said.arguments + ("time" to localNow().plusSeconds(2).withNano(0).toString())).also { it.said = said.said } else said
                val result = if (ASK_FIRST.containsMatchIn(call.id)) null else if (NOT_IN_ROUTINES.containsMatchIn(call.id)) ActionResult.Failed(NotHere) else attempt(actions, call)
                if (result == null || result is ActionResult.ConfirmationRequired || result is ActionResult.ChoiceRequired || result is ActionResult.UnlockRequired) {
                    hardware.tell(routine, Waiting.inLanguage(language) + " " + call.said, ask = call.said)
                    lines += "${call.said}: ${Waiting.inLanguage(language)}"
                    continue
                }
                val text = texts.result(result, language)
                // Private words stay out of the history, and are not said aloud next to a locked phone.
                val private = result is ActionResult.Done && result.isPrivate
                if (result !is ActionResult.Done) ok = false
                lines += if (private) call.said else text
                if (speak && call === said && !(private && (actions.isLocked() || actions.kids))) speaker.say(text)
            }
        }
        val run = RoutineRun(routine = routine.id, at = now.millis(), ok = ok, text = lines.joinToString("\n"))
        if (dao.find(routine.id) != null) { dao.add(run); dao.tidy() }
        if (!ok) hardware.tell(routine, run.text, ask = null)
        return run
    }

    private suspend fun attempt(actions: ActionRegistry, first: ActionCall): ActionResult {
        var call = first
        val tried = mutableSetOf<String>()
        while (true) {
            val result = actions.run(call.id, call.arguments, unattended = true)
            tried += call.id
            if (result !is ActionResult.NotUnderstood) return result
            val last = call
            call = commands.think { other(last, tried) } ?: return result
        }
    }

    private companion object {
        val NotClear = LocalizedText("לא הבנתי את הפקודה.", "I did not understand this command.")
        val NotHere = LocalizedText("הפקודה הזאת לא יכולה לרוץ בשגרה.", "This command cannot run in a routine.")
        val Waiting = LocalizedText("מחכה לאישור:", "Waiting for a yes:")
    }
}
