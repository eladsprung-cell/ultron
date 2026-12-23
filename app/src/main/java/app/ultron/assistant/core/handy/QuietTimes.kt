package app.ultron.assistant.core.handy

import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Whether small extras, such as sounds and celebrations, should stay away: Do Not Disturb, quiet hours, Shabbat mode or a call. */
@Singleton
class QuietTimes @Inject constructor(private val settings: SettingsStore, private val box: AlertBox, private val shabbat: ShabbatMode, private val now: Now) {
    suspend fun now(): Boolean {
        val set = settings.current()
        val hour = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).hour
        return box.doNotDisturb() || box.inCall() || within(hour, set.quietFrom, set.quietTo) || shabbat.active()
    }

    companion object { fun within(hour: Int, from: Int, to: Int) = if (from <= to) hour in from until to else hour >= from || hour < to }
}
