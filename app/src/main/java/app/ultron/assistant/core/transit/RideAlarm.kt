package app.ultron.assistant.core.transit

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.core.schedule.openApp
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** [planned] is the time of arrival in milliseconds, when the ride is known. */
data class RideState(val stop: LocalizedText, val lat: Double, val lon: Double, val train: Boolean, val planned: Long?, val meters: Int? = null, val warning: RideWatch.Warning? = null)

/** "Wake me at the stop". The location is followed only while [state] is not null, and is never saved. */
@Singleton
class RideAlarm @Inject constructor(private val hardware: TransitHardware) {
    val state = MutableStateFlow<RideState?>(null)
    fun start(ride: RideState) { state.value = ride; hardware.startRide() }
    fun stop(): Boolean = (state.value != null).also { state.value = null; hardware.stopRide() }
}

class AndroidTransitHardware @Inject constructor(@param:ApplicationContext private val context: Context) : TransitHardware {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val check get() = PendingIntent.getBroadcast(context, 0, Intent(context, TransitReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    override fun setCheck(at: Long, last: Boolean) = when {
        !alarms.canScheduleExactAlarms() -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check)
        last -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, openApp(context)), check)
        else -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check)
    }
    override fun cancelCheck() = alarms.cancel(check)
    override fun startRide() { ContextCompat.startForegroundService(context, Intent(context, RideService::class.java)) }
    // A service that is still starting ends by itself, because there is no ride any more. Android closes the app if it is stopped before its notification.
    override fun stopRide() { if (RideService.running) context.stopService(Intent(context, RideService::class.java)) }
    override fun locationOn() = context.getSystemService(LocationManager::class.java).isLocationEnabled
}

@AndroidEntryPoint
class TransitReceiver : BroadcastReceiver() {
    @Inject lateinit var alerts: LeaveAlerts
    @Inject @MainScope lateinit var scope: CoroutineScope
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch { try { alerts.check() } finally { result.finish() } }
    }
}

/** Follows the location during one ride, with a notification that says so. */
@AndroidEntryPoint
class RideService : Service() {
    @Inject lateinit var alarm: RideAlarm
    @Inject @MainScope lateinit var scope: CoroutineScope
    private var watch: RideWatch? = null
    private var loop: Job? = null
    private var player: MediaPlayer? = null
    private var awake: PowerManager.WakeLock? = null
    private val locations by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val manager by lazy { getSystemService(NotificationManager::class.java) }

    private val heard = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            // An old location that arrives late must not count as a good one.
            val seen = result.lastLocation?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 20_000_000_000 } ?: return
            act(watch?.fix(seen.latitude, seen.longitude, seen.accuracy, seen.speed, System.currentTimeMillis()))
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ride = alarm.state.value
        if (intent?.action == STOP || ride == null) {
            // Android closes the app if a service that was started this way never shows its notification.
            if (loop == null) runCatching { show(ride ?: RideState(LocalizedText("", ""), 0.0, 0.0, false, null)) }
            alarm.state.value = null
            stopSelf()
            return START_NOT_STICKY
        }
        try { show(ride); running = true; follow(ride) } catch (e: SecurityException) { ErrorLog.note("ride", e); alarm.state.value = null; stopSelf() }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun follow(ride: RideState) {
        loop?.cancel(); quiet(); locations.removeLocationUpdates(heard)
        watch = RideWatch(ride.lat, ride.lon, ride.train, ride.planned).apply { start(System.currentTimeMillis()) }
        if (awake == null) awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:ride").apply { acquire(LIMIT) }
        locations.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000).build(), heard, Looper.getMainLooper())
        loop = scope.launch {
            val end = System.currentTimeMillis() + LIMIT
            while (System.currentTimeMillis() < end) { delay(5_000); act(watch?.clock(System.currentTimeMillis())); if (watch?.finished(System.currentTimeMillis()) == true) break }
            stopSelf()
        }
    }

    private fun act(warning: RideWatch.Warning?) {
        val ride = alarm.state.value ?: return
        val next = ride.copy(meters = watch?.distance?.toInt(), warning = warning ?: ride.warning)
        alarm.state.value = next
        // The notification changes at most when something can be seen in it.
        if (warning != null || next.meters?.div(100) != ride.meters?.div(100)) show(next)
        when (warning) {
            null -> Unit
            RideWatch.Warning.WEAK -> buzz(1)
            RideWatch.Warning.SOON, RideWatch.Warning.SOON_BY_TIMETABLE -> { buzz(2); ring(6_000) }
            else -> { buzz(6); ring(30_000) }
        }
    }

    private fun words(warning: RideWatch.Warning?) = when (warning) {
        null -> R.string.ride_on
        RideWatch.Warning.SOON -> R.string.ride_soon
        RideWatch.Warning.NOW -> R.string.ride_now
        RideWatch.Warning.WEAK -> R.string.ride_weak
        RideWatch.Warning.SOON_BY_TIMETABLE -> R.string.ride_soon_plan
        RideWatch.Warning.NOW_BY_TIMETABLE -> R.string.ride_now_plan
        RideWatch.Warning.PASSED -> R.string.ride_passed
    }

    private fun show(ride: RideState) {
        val context = inAppLanguage()
        val language = Language.of(context.resources.configuration.locales[0].language) ?: Language.ENGLISH
        // The sound and the vibration are ours, because a notification may be silent.
        manager.createNotificationChannel(NotificationChannel("ride", context.getString(R.string.ride_channel), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        val stop = PendingIntent.getService(this, 0, Intent(this, RideService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val far = ride.meters?.let { context.getString(R.string.ride_meters, if (it < 1_000) context.getString(R.string.ride_m, it / 50 * 50) else context.getString(R.string.ride_km, it / 1_000f)) }
        val notification: Notification = NotificationCompat.Builder(context, "ride").setSmallIcon(R.drawable.ic_lists).setContentTitle(context.getString(words(ride.warning), ride.stop.inLanguage(language)))
            .setContentText(listOfNotNull(far, context.getString(R.string.ride_can_miss)).joinToString(" ")).setOngoing(true).setCategory(NotificationCompat.CATEGORY_ALARM).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(this)).addAction(0, context.getString(R.string.ring_stop), stop).build()
        ServiceCompat.startForeground(this, 21, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    private fun buzz(times: Int) = getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
        VibrationEffect.createWaveform(LongArray(times * 2) { if (it % 2 == 0) 250 else 700 }, -1), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
    )

    private fun ring(millis: Long) {
        quiet()
        val sound = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
        // A sound file that is missing must not stop the vibration and the notification.
        player = runCatching { MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); setDataSource(this@RideService, sound); isLooping = true; prepare(); start() } }.onFailure { ErrorLog.note("ride sound", it) }.getOrNull()
        val mine = player
        scope.launch { delay(millis); if (player === mine) quiet() }
    }
    private fun quiet() { player?.runCatching { stop(); release() }; player = null }

    override fun onDestroy() {
        running = false
        locations.removeLocationUpdates(heard)
        loop?.cancel(); quiet()
        awake?.takeIf { it.isHeld }?.release()
        alarm.state.value = null
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        private const val LIMIT = 4 * 60 * 60_000L
        @Volatile internal var running = false
    }
}
