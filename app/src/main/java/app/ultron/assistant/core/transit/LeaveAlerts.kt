package app.ultron.assistant.core.transit

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.schedule.inAppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** The parts of Android that the two transport alerts need. */
interface TransitHardware {
    fun setCheck(at: Long, last: Boolean)
    fun cancelCheck()
    fun startRide()
    fun stopRide()
    fun locationOn(): Boolean
}

/** [told] is the time to leave that the user heard last. */
data class LeaveAlert(val route: Int, val stop: Int, val title: LocalizedText, val place: LocalizedText, val rideStart: LocalDateTime, val planned: LocalDateTime, val walk: Int, val spare: Int, val told: LocalDateTime) {
    val leave: LocalDateTime get() = planned.minusMinutes((walk + spare).toLong())
}

/** "Leave now". Looks at the live time a few times before, and only this ride. */
@Singleton
class LeaveAlerts @Inject constructor(
    @param:ApplicationContext private val context: Context, private val desk: TransitDesk, private val hardware: TransitHardware, private val box: AlertBox, private val settings: SettingsStore, private val now: Now,
) {
    private val file = context.getSharedPreferences("transit", Context.MODE_PRIVATE)
    private val lock = Mutex()
    val alert = MutableStateFlow(file.getString("leave", null)?.let { runCatching { read(it) }.getOrNull() })

    private fun save(new: LeaveAlert?) { alert.value = new; file.edit { if (new == null) remove("leave") else putString("leave", write(new)) } }
    private fun millis(time: LocalDateTime) = time.atZone(ISRAEL).toInstant().toEpochMilli()

    suspend fun set(departure: Departure, walk: Int): LeaveAlert {
        val spare = settings.current().transitSpare
        val table = desk.table()
        val leave = departure.time.minusMinutes((walk + spare).toLong())
        return LeaveAlert(departure.pattern.route, departure.stop.code, desk.title(table, departure.pattern), departure.stop.both(), departure.rideStart, departure.time, walk, spare, leave).also { save(it); plan(leave) }
    }

    fun cancel(): Boolean = (alert.value != null).also { save(null); hardware.cancelCheck() }

    /** After a restart Android forgets the alarms. */
    fun arm() { alert.value?.let { plan(it.told) } }

    private fun plan(leave: LocalDateTime) {
        val at = millis(leave)
        val left = at - now.millis()
        // Android lets a sleeping phone wake up only every nine minutes or so, except for the last one.
        val next = CHECKS.firstOrNull { left > it + 60_000 }
        hardware.setCheck(if (next == null) maxOf(at, now.millis() + 1_000) else at - next, last = next == null)
    }

    private suspend fun find(alert: LeaveAlert): Departure? {
        val table = desk.table()
        return desk.stopsByCode(table, setOf(alert.stop)).firstNotNullOfOrNull { stop -> Planner(table).departures(stop, alert.planned.minusMinutes(20), alert.planned.plusMinutes(20)) { pattern, _ -> pattern.route == alert.route }.find { it.rideStart == alert.rideStart } }
    }

    /** Called by the alarm. */
    suspend fun check() = lock.withLock {
        val alert = alert.value ?: return@withLock
        val time = desk.time()
        if (time > alert.planned.plusMinutes(40)) return@withLock save(null)
        val live = try { find(alert)?.let { desk.liveOf(it) } } catch (_: TransitProblem) { null }
        val comes = live?.time?.atZone(ISRAEL)?.toLocalDateTime() ?: alert.planned
        val leave = comes.minusMinutes((alert.walk + alert.spare).toLong())
        val language = context.inAppLanguage().resources.configuration.locales[0].let { Language.of(it.language) } ?: Language.ENGLISH
        val clock = "%02d:%02d".format(Locale.ROOT, comes.hour, comes.minute)
        val source = if (live != null) LocalizedText("חי, בהערכה", "live estimate") else LocalizedText("לפי לוח הזמנים", "from the timetable")
        if (!time.isBefore(leave.minusSeconds(40))) {
            save(null)
            hardware.cancelCheck()
            box.show("leave", LocalizedText("לצאת עכשיו! ${alert.title.hebrew} ב-$clock (${source.hebrew}), מ${alert.place.hebrew}", "Leave now! ${alert.title.english} at $clock (${source.english}), from ${alert.place.english}").inLanguage(language), sound = true)
        } else {
            val moved = java.time.temporal.ChronoUnit.MINUTES.between(alert.told, leave)
            if (moved !in -1..1) {
                val at = "%02d:%02d".format(Locale.ROOT, leave.hour, leave.minute)
                box.show("leave", LocalizedText("השתנה: לצאת ב-$at. ${alert.title.hebrew} מגיע ב-$clock (${source.hebrew})", "Changed: leave at $at. ${alert.title.english} comes at $clock (${source.english})").inLanguage(language), sound = false)
                save(alert.copy(told = leave))
            }
            plan(leave)
        }
    }

    companion object {
        private val CHECKS = listOf(20 * 60_000L, 10 * 60_000L)
        private fun JSONObject.both(name: String) = LocalizedText(getString(name + "He"), getString(name + "En"))
        internal fun write(a: LeaveAlert) = JSONObject().put("route", a.route).put("stop", a.stop).put("titleHe", a.title.hebrew).put("titleEn", a.title.english).put("placeHe", a.place.hebrew).put("placeEn", a.place.english)
            .put("start", "${a.rideStart}").put("planned", "${a.planned}").put("walk", a.walk).put("spare", a.spare).put("told", "${a.told}").toString()
        internal fun read(text: String) = JSONObject(text).run { LeaveAlert(getInt("route"), getInt("stop"), both("title"), both("place"), LocalDateTime.parse(getString("start")), LocalDateTime.parse(getString("planned")), getInt("walk"), getInt("spare"), LocalDateTime.parse(getString("told"))) }
    }
}
