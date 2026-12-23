package app.ultron.assistant.core.routine

import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import android.provider.CalendarContract
import android.database.ContentObserver
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.handy.ShabbatMode
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.speech.Speaker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The parts of Android that the proactive alerts need. */
interface AlertBox {
    /** Percent, or null while charging. */
    fun batteryLeft(): Int?
    fun doNotDisturb(): Boolean
    /** [open] is a screen of Ultron for the tap. */
    fun show(id: String, text: String, sound: Boolean, open: String? = null)
    /** Short answers to [who]. Each is a button that opens one of Ultron's screens. Nothing is sent by it. */
    fun suggest(id: String, who: String, answers: List<Pair<String, String>>) = Unit
    /** The last place the phone knew anyway. Nothing is measured for it. Null without the permission. */
    fun lastPlace(): Pair<Double, Double>?
    fun inCall(): Boolean
    /** The app shows that something is going on, such as a download. */
    fun busy(app: String): Boolean = false
    /** Looks again at this time. Up to an hour ahead, so it need not be exact unless [exact]. */
    fun lookAgain(at: Long, exact: Boolean)
    fun stopLooking()
    /** Something in the calendar changed. Only while Ultron is running, and only with the calendar permission. */
    fun calendarChanges(): Flow<Unit>
}

class AndroidAlertBox @Inject constructor(@param:ApplicationContext private val context: Context, private val alerts: app.ultron.assistant.core.messages.AndroidAlerts) : AlertBox {
    override fun busy(app: String) = alerts.busy(app)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override fun batteryLeft(): Int? {
        val now = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return if (now.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) null else now.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / now.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    }

    override fun doNotDisturb() = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL

    override fun inCall() = context.getSystemService(android.media.AudioManager::class.java).mode != android.media.AudioManager.MODE_NORMAL

    override fun lastPlace(): Pair<Double, Double>? = try {
        val manager = context.getSystemService(android.location.LocationManager::class.java)
        manager.getProviders(true).mapNotNull(manager::getLastKnownLocation).filter { System.currentTimeMillis() - it.time < 15 * 60_000 }.maxByOrNull { it.time }?.let { it.latitude to it.longitude }
    } catch (_: SecurityException) { null }

    override fun show(id: String, text: String, sound: Boolean, open: String?) {
        val channel = if (sound) "proactive" else "proactive_quiet"
        notifications.createNotificationChannel(NotificationChannel(channel, context.inAppLanguage().getString(if (sound) R.string.proactive else R.string.proactive_quiet), if (sound) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW))
        notifications.notify("proactive-$id", 0, app.ultron.assistant.ui.quick.Popups.dress(NotificationCompat.Builder(context, channel), context, text).setSmallIcon(R.drawable.ic_lists).setContentTitle(text).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(if (open == null) openApp(context) else PendingIntent.getActivity(context, id.hashCode(), Intent(context, app.ultron.assistant.UltronActivity::class.java).putExtra(app.ultron.assistant.UltronActivity.EXTRA_OPEN, open), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build())
    }

    override fun suggest(id: String, who: String, answers: List<Pair<String, String>>) {
        val words = context.inAppLanguage()
        notifications.createNotificationChannel(NotificationChannel("replies", words.getString(R.string.replies_title), NotificationManager.IMPORTANCE_LOW))
        val made = NotificationCompat.Builder(context, "replies").setSmallIcon(R.drawable.ic_chat).setContentTitle(words.getString(R.string.replies_for, who)).setVisibility(NotificationCompat.VISIBILITY_SECRET).setAutoCancel(true).setTimeoutAfter(30 * 60_000L)
        answers.forEachIndexed { i, (text, open) ->
            made.addAction(0, text, PendingIntent.getActivity(context, ("$id-$i").hashCode(), Intent(context, app.ultron.assistant.UltronActivity::class.java).putExtra(app.ultron.assistant.UltronActivity.EXTRA_OPEN, open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        // One for all, so that a busy chat does not fill the screen.
        notifications.notify("replies", 0, made.build())
    }

    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val pending get() = PendingIntent.getBroadcast(context, 0, RoutineReceiver.intent(context, RoutineReceiver.LOOK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    override fun stopLooking() = alarms.cancel(pending)

    override fun calendarChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) { override fun onChange(selfChange: Boolean) { trySend(Unit) } }
        try { context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) } catch (_: SecurityException) { /* No permission, so there is nothing to follow. */ }
        trySend(Unit) // A change during the registration would be lost, so there is one more look after it.
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    override fun lookAgain(at: Long, exact: Boolean) {
        if (exact && alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }
}

/** A flight in the calendar: the word itself, or a flight number next to an airport word. */
internal fun isFlight(event: CalendarEvent): Boolean {
    val text = "${event.title} ${event.place}"
    return Regex("""\b(flight|flying to|boarding)\b|(?<![א-ת])ה?טיסה|(?<![א-ת])טסים|(?<![א-ת])טס(ה)? ל""", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
        Regex("""\b[A-Z][A-Z0-9] ?\d{2,4}\b""").containsMatchIn(text) && Regex("""\b(airport|terminal|TLV)\b|נתב["״]?ג|שדה התעופה""", RegexOption.IGNORE_CASE).containsMatchIn(text)
}

/** Says something before it is asked: a meeting soon, a low battery, a flight tomorrow. Each of them once. */
@Singleton
class Proactive @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SettingsStore,
    private val calendar: CalendarBox,
    private val device: DeviceState,
    private val box: AlertBox,
    private val speaker: Speaker,
    private val texts: SpokenTexts,
    private val gate: Gate,
    private val now: Now,
    private val shabbat: ShabbatMode? = null,
    private val happenings: app.ultron.assistant.core.mind.Happenings? = null,
    private val driving: app.ultron.assistant.core.drive.DrivingState? = null,
    private val quiet: dagger.Lazy<app.ultron.assistant.core.messages.SmartQuiet>? = null,
    private val diary: dagger.Lazy<app.ultron.assistant.core.notes.DiaryBook>? = null,
    private val tip: dagger.Lazy<app.ultron.assistant.core.handy.DailyTip>? = null,
    private val practices: app.ultron.assistant.core.handy.Practices? = null,
    private val dates: app.ultron.assistant.core.handy.KeptDates? = null,
    private val icon: dagger.Lazy<app.ultron.assistant.core.looks.AppIcon>? = null,
    private val sleep: app.ultron.assistant.core.handy.SleepTimes? = null,
    private val meeting: app.ultron.assistant.core.schedule.FirstMeeting? = null,
) {
    /** What was already said, with the time. */
    private val said = context.getSharedPreferences("proactive", Context.MODE_PRIVATE)
    private val lock = Mutex()

    /** Looks when an alert is turned on or changed, and when a meeting is added. Otherwise a meeting in half an hour could be missed. */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    suspend fun keepWatch() = settings.settings.map { listOf(it.alertMeetings, it.alertBattery, it.alertFlights, it.meetingMinutes, it.batteryLevel, it.shabbatMode, it.askHow, it.smartQuiet, it.diary, it.dailyTip, it.datesOn, it.keptDates, it.practicesOn) }.distinctUntilChanged()
        .flatMapLatest { wanted -> if (wanted[0] == true && device.isGranted(AppPermission.CALENDAR)) box.calendarChanges().debounce(3_000).onStart { emit(Unit) } else flowOf(Unit) }
        .collect { look() }

    suspend fun look() = lock.withLock {
        val set = settings.current()
        // Also when it was just turned off, to bring the normal icon back.
        icon?.get()?.look()
        // With all alerts off, the phone need not wake up for them.
        if (!(set.meetingAlarm && set.meetingRule.isNotEmpty()) && !set.sleepLearn && !set.iconFollows && !set.alertMeetings && !set.alertBattery && !set.alertFlights && !set.shabbatMode && !set.askHow && !set.diary && !set.dailyTip && !set.practicesOn && !set.datesOn && (quiet?.get()?.next ?: 0L) == 0L) return@withLock box.stopLooking()
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
        var next = time.plusHours(1)
        var exact = false
        diary?.get()?.write(texts.screenLanguage)
        if (set.meetingAlarm && set.meetingRule.isNotEmpty() && !gate.kids) {
            meeting?.check()?.let { box.show("first-meeting", it.inLanguage(texts.screenLanguage), sound = goodMoment(), open = null) }
            time.toLocalDate().atTime(app.ultron.assistant.core.schedule.FirstMeeting.EVENING, 0).let { if (it > time && it < next) { next = it; exact = true } }
        }
        if (set.sleepLearn && goodMoment()) sleep?.look()?.let { hours ->
            sleep.asked(hours)
            offer("sleep-times", LocalizedText("נראה שהשינה היא בערך מ-${hours.first} עד ${hours.second}. להיות בשקט בשעות האלה?", "Looks like you sleep from about ${hours.first} to ${hours.second}. Stay quiet then?"), "sleep_times")
        }
        quiet?.get()?.let {
            it.due()?.let { said ->
                box.show("held", said.inLanguage(texts.screenLanguage), sound = goodMoment(), open = "held")
                if (set.quietAloud && !device.isLocked() && goodMoment()) speaker.say(said.inLanguage(texts.screenLanguage))
            }
            if (it.next != 0L) LocalDateTime.ofInstant(Instant.ofEpochMilli(it.next), ZoneId.systemDefault()).let { at -> if (at < next) { next = at; exact = true } }
        }
        shabbat?.next()?.let { rest ->
            // Nothing is said until it is over. Meetings and the battery are looked at again right after it.
            if (rest.candles <= time) return@withLock box.lookAgain(rest.end.plusMinutes(1).toMillis(), exact = false)
            val moment = rest.candles.minusMinutes(BEFORE_SHABBAT)
            if (moment <= time) {
                say("shabbat-${rest.candles}", LocalizedText("${rest.name.hebrew} ב-${Say.time(rest.candles)}. מאז ועד ${Say.time(rest.end)} ביציאה אני לא מדבר מעצמי. שעונים מעוררים ימשיכו לצלצל.", "${rest.name.english} starts at ${Say.time(rest.candles)}. From then until it ends at ${Say.time(rest.end)} I will not speak on my own. Alarms still ring."), time, aloud = true)
                if (rest.candles < next) { next = rest.candles; exact = true }
            } else if (moment < next) { next = moment; exact = true }
        }
        if (set.alertMeetings || set.alertBattery || set.alertFlights) {
            if ((set.alertMeetings || set.alertFlights) && device.isGranted(AppPermission.CALENDAR)) {
                val events = runCatching { calendar.between(time, time.toLocalDate().plusDays(2).atStartOfDay()) }.onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it }.getOrDefault(emptyList())
                if (set.alertMeetings) events.filter { !it.allDay && it.start > time }.forEach { event ->
                    val moment = event.start.minusMinutes(set.meetingMinutes.toLong())
                    if (moment <= time) {
                        val minutes = java.time.Duration.between(time, event.start).toMinutes().coerceAtLeast(1)
                        val length = Say.duration(minutes * 60)
                        say("meeting-${event.id}-${event.start}", LocalizedText("בעוד ${length.hebrew}: ${event.title}", "In ${length.english}: ${event.title}"), time)
                    } else if (moment < next) { next = moment; exact = true }
                }
                val tomorrow = time.toLocalDate().plusDays(1)
                if (set.alertFlights && time.hour >= FLIGHTS_FROM) events.filter { it.start.toLocalDate() == tomorrow && isFlight(it) }.forEach { event ->
                    val at = if (event.allDay) LocalizedText("", "") else LocalizedText(" ב-${Say.time(event.start)}", " at ${Say.time(event.start)}")
                    say("flight-${event.id}-${event.start}", LocalizedText("מחר יש טיסה${at.hebrew}: ${event.title}", "There is a flight tomorrow${at.english}: ${event.title}"), time)
                }
            }
            val left = box.batteryLeft()
            // Charging, or a clearly higher level, starts over. Hovering around the level does not.
            if (left == null || left > set.batteryLevel + 10) said.edit { remove("battery") }
            else if (set.alertBattery && left <= set.batteryLevel) say("battery", LocalizedText("נשארו $left אחוז סוללה. כדאי לטעון.", "$left percent battery left. Time to charge."), time)
        }
        happenings?.due()?.let { event ->
            if (goodMoment()) { happenings.asked(event); offer("how-${event.id}", event.question, "how/${event.id}") }
        }
        happenings?.next()?.let { at -> LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()).let { if (it < next) next = it } }
        if (set.dailyTip && !device.isLocked() && goodMoment()) tip?.get()?.next(time)?.let { said -> box.show("tip", said.inLanguage(texts.screenLanguage), sound = false, open = "capabilities") }
        if (set.practicesOn && practices != null) {
            // At a bad moment it is asked later the same day.
            if (goodMoment()) practices.due(time).forEach { one ->
                val question = LocalizedText("${one.name}: עשית את זה היום?", "${one.name}: did you do it today?").inLanguage(texts.screenLanguage)
                box.show("habit-${one.name}", question, sound = true, open = "habits")
                if (set.alertsAloud && !device.isLocked()) speaker.say(question)
            }
            practices.next(time)?.let { if (it < next) { next = it; exact = true } }
        }
        if (set.datesOn && dates != null) {
            if (goodMoment()) dates.due(time).forEach { (one, day) ->
                val days = java.time.temporal.ChronoUnit.DAYS.between(time.toLocalDate(), day)
                val said = when (days) { 0L -> LocalizedText("היום: ${one.name}.", "Today: ${one.name}."); 1L -> LocalizedText("מחר: ${one.name}.", "Tomorrow: ${one.name}."); 2L -> LocalizedText("בעוד יומיים: ${one.name}.", "In 2 days: ${one.name}."); else -> LocalizedText("בעוד $days ימים: ${one.name}.", "In $days days: ${one.name}.") }.inLanguage(texts.screenLanguage)
                box.show("date-${one.name}", said, sound = true, open = "dates")
                if (set.alertsAloud && !device.isLocked()) speaker.say(said)
            }
            dates.next(time)?.let { if (it < next) { next = it; exact = true } }
        }
        val old = now.millis() - 7 * 86_400_000L
        said.edit { said.all.forEach { (key, at) -> if (key != "battery" && (at as Long) < old) remove(key) } }
        box.lookAgain(next.toMillis(), exact)
    }

    private suspend fun say(id: String, text: LocalizedText, time: LocalDateTime, aloud: Boolean = false) {
        if (said.contains(id) || gate.kids) return
        said.edit(commit = true) { putLong(id, now.millis()) }
        val set = settings.current()
        val quiet = box.doNotDisturb() || inQuietHours(time.hour, set.quietFrom, set.quietTo)
        val words = text.inLanguage(texts.screenLanguage)
        box.show(id, words, sound = !quiet)
        // Titles of meetings are private, so nothing is said next to a locked phone.
        if (aloud && !quiet || set.alertsAloud && !quiet && !device.isLocked()) speaker.say(words)
    }

    /** Not at night, in Do Not Disturb, on Shabbat, in a call, while driving or for a child. */
    suspend fun goodMoment(): Boolean {
        val set = settings.current()
        val hour = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).hour
        return !gate.kids && !box.doNotDisturb() && !inQuietHours(hour, set.quietFrom, set.quietTo) && !box.inCall() && driving?.on?.value != true && shabbat?.active() != true
    }

    /** A quiet notification that opens a screen. */
    fun offer(id: String, text: LocalizedText, open: String) = box.show(id, text.inLanguage(texts.screenLanguage), sound = false, open = open)

    private fun inQuietHours(hour: Int, from: Int, to: Int) = if (from <= to) hour in from until to else hour >= from || hour < to

    private companion object { const val FLIGHTS_FROM = 18; const val BEFORE_SHABBAT = 20L }
}
