package app.ultron.assistant.core.routine

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.phone.EarbudsMemory
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.di.MainScope
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
class AndroidRoutineHardware @Inject constructor(@param:ApplicationContext private val context: Context, private val places: PlaceBook, private val permissions: PermissionManager) : RoutineHardware {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun setTime(id: Long, at: Long) {
        // Without the permission for exact alarms it still runs, but Android may delay it.
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, time(id)) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, time(id))
    }

    override fun cancelTime(id: Long) = alarms.cancel(time(id))
    private fun time(id: Long) = PendingIntent.getBroadcast(context, id.toInt(), RoutineReceiver.intent(context, RoutineReceiver.TIME).putExtra(RoutineReceiver.ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    @SuppressLint("MissingPermission")
    override fun setPlaces(routines: List<Routine>) {
        val client = LocationServices.getGeofencingClient(context)
        // Google's service adds the event to this intent, so it has to be changeable. It names our own receiver only.
        val pending = PendingIntent.getBroadcast(context, 0, RoutineReceiver.intent(context, RoutineReceiver.PLACE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val fences = routines.mapNotNull { routine ->
            val place = places.find(routine.on.name) ?: return@mapNotNull null
            Geofence.Builder().setRequestId(routine.id.toString()).setCircularRegion(place.latitude, place.longitude, RADIUS).setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(if (routine.on.kind == TriggerKind.ARRIVE) Geofence.GEOFENCE_TRANSITION_ENTER else Geofence.GEOFENCE_TRANSITION_EXIT).build()
        }
        client.removeGeofences(pending).addOnCompleteListener {
            if (fences.isEmpty() || !permissions.isGranted(AppPermission.LOCATION_ALWAYS)) return@addOnCompleteListener
            // No starting trigger: being at home already is not arriving at home.
            client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build(), pending).addOnFailureListener { ErrorLog.note("places", it) }
        }
    }

    override fun watchPower(on: Boolean) { RoutineService.command(context, if (on) RoutineService.WATCH else RoutineService.REST) }

    override fun tell(routine: Routine, text: String, ask: String?) {
        val words = context.inAppLanguage()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("routines", words.getString(R.string.routines), NotificationManager.IMPORTANCE_DEFAULT))
        val open = if (ask == null) openApp(context) else PendingIntent.getActivity(context, ask.hashCode(), Intent(context, UltronActivity::class.java).putExtra(EXTRA_ASK, ask).putExtra(EXTRA_TOKEN, token(context)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify("routine-${routine.id}-${ask.orEmpty()}", 0, app.ultron.assistant.ui.quick.Popups.dress(NotificationCompat.Builder(context, "routines").setStyle(NotificationCompat.BigTextStyle().bigText(text)), context, routine.name, text).setSmallIcon(R.drawable.ic_lists).setContentTitle(routine.name).setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        const val EXTRA_ASK = "ultron_ask"
        const val EXTRA_TOKEN = "ultron_ask_token"

        /** A secret only Ultron's own notifications carry, so another app cannot make Ultron propose a command. */
        fun token(context: Context): String {
            val prefs = context.getSharedPreferences("routine_ask", Context.MODE_PRIVATE)
            return prefs.getString("token", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("token", it).apply() }
        }
        private const val RADIUS = 150f
    }
}

/** Android calls this for times, places, restarts and Ultron's own hourly look at the calendar and battery. */
@AndroidEntryPoint
class RoutineReceiver : BroadcastReceiver() {
    @Inject lateinit var routines: Routines
    @Inject lateinit var proactive: Proactive
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    TIME -> {
                        val id = intent.getLongExtra(ID, 0)
                        routines.arm() // The next day first, so it does not depend on this run.
                        RoutineService.run(context, listOf(id), routines)
                    }
                    PLACE -> {
                        val event = GeofencingEvent.fromIntent(intent) ?: return@launch
                        if (event.hasError()) ErrorLog.note("places ${event.errorCode}") else RoutineService.run(context, event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.toLongOrNull() }, routines)
                    }
                    LOOK -> proactive.look()
                    in RESTARTS -> { routines.arm(); proactive.look() }
                }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val TIME = "app.ultron.assistant.ROUTINE_TIME"
        const val PLACE = "app.ultron.assistant.ROUTINE_PLACE"
        const val LOOK = "app.ultron.assistant.LOOK"
        const val ID = "id"
        private val RESTARTS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
        fun intent(context: Context, action: String) = Intent(context, RoutineReceiver::class.java).setAction(action)
    }
}

/** Android delivers these also when Ultron is closed. */
@AndroidEntryPoint
class BluetoothReceiver : BroadcastReceiver() {
    @Inject lateinit var routines: Routines
    @Inject lateinit var earbuds: EarbudsMemory
    @Inject lateinit var driving: app.ultron.assistant.core.drive.Driving
    @Inject @MainScope lateinit var scope: CoroutineScope

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val kind = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> TriggerKind.CONNECTED
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> TriggerKind.DISCONNECTED
            else -> return
        }
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val name = device.alias ?: device.name ?: return
        val result = goAsync()
        scope.launch {
            try {
                driving.bluetooth(name, kind == TriggerKind.CONNECTED)
                if (device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO) earbuds.seen(name)
                val waiting = routines.waitingFor(kind) { NameMatcher.find(it.name, listOf(name)) { one -> listOf(one) }.isNotEmpty() }
                if (waiting.isNotEmpty()) RoutineService.run(context, waiting.map { it.id }, routines)
            } finally {
                result.finish()
            }
        }
    }
}

/** Keeps Ultron awake while a routine runs, and as long as a routine waits for the charger or the battery level. */
@AndroidEntryPoint
class RoutineService : Service() {
    @Inject lateinit var routines: Routines
    @Inject lateinit var speaker: Speaker
    @Inject @MainScope lateinit var scope: CoroutineScope
    private var watching = false
    private var running = 0
    private var level = -1
    private var job: Job? = null

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> start(TriggerKind.CHARGING)
                Intent.ACTION_POWER_DISCONNECTED -> start(TriggerKind.UNPLUGGED)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val now = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val before = level
                    level = now
                    // Only while passing the level on the way down, so it happens once.
                    if (before > now) start(TriggerKind.BATTERY) { it.level in now until before }
                }
            }
        }
    }

    private fun start(kind: TriggerKind, fits: (Trigger) -> Boolean = { true }) { scope.launch { work(routines.waitingFor(kind, fits)) } }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, ID, notification(), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (e: IllegalStateException) {
            ErrorLog.note("routine service", e)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            REST -> watch(false)
            WATCH, null -> watch(true) // Android started it again after closing it.
            RUN -> intent.getLongArrayExtra(IDS)?.let { ids ->
                // Counted before the database is read, so endIfDone below cannot stop the service before the routine starts.
                running++
                scope.launch { try { work(ids.toList().mapNotNull { routines.find(it) }.filter { it.enabled }) } finally { running--; endIfDone() } }
            }
        }
        endIfDone()
        return if (watching) START_STICKY else START_NOT_STICKY
    }

    private fun watch(on: Boolean) {
        if (on == watching) return
        watching = on
        // Also after Android restarted the service in a new process, so that REST is not skipped later.
        if (on) watchedBefore = true
        if (on) {
            ContextCompat.registerReceiver(this, power, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else unregisterReceiver(power)
    }

    private suspend fun work(all: List<Routine>) {
        running++
        try {
            all.forEach { routines.happened(it) }
            delay(500)
            withTimeoutOrNull(180_000) { speaker.awaitQuiet() }
        } finally {
            running--
            endIfDone()
        }
    }

    private fun endIfDone() {
        job?.cancel()
        job = scope.launch { delay(1_000); if (running == 0 && !watching) stopSelf() }
    }

    override fun onDestroy() {
        job?.cancel()
        watch(false)
        super.onDestroy()
    }

    private fun notification(): Notification {
        val words = inAppLanguage()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("routine_watch", words.getString(R.string.routine_watch), NotificationManager.IMPORTANCE_MIN))
        return NotificationCompat.Builder(this, "routine_watch").setSmallIcon(R.drawable.ic_lists).setContentTitle(words.getString(R.string.routine_watch)).setContentIntent(openApp(this)).setOngoing(true).build()
    }

    companion object {
        const val WATCH = "watch"
        const val REST = "rest"
        const val RUN = "run"
        private const val IDS = "ids"
        private const val ID = 71
        private var watchedBefore = false

        /** False when Android does not allow a service to start at this moment. */
        fun command(context: Context, action: String, ids: LongArray? = null): Boolean {
            if (action == REST && !watchedBefore) return true
            val started = try {
                ContextCompat.startForegroundService(context, Intent(context, RoutineService::class.java).setAction(action).putExtra(IDS, ids))
                true
            } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one of these.
                ErrorLog.note("routine start", e)
                false
            }
            if (action != RUN) watchedBefore = action == WATCH && started
            return started
        }

        suspend fun run(context: Context, ids: List<Long>, routines: Routines) {
            // Without the service Android gives only a few seconds. Short routines still finish.
            if (!command(context, RUN, ids.toLongArray())) withTimeoutOrNull(9_000) { ids.mapNotNull { routines.find(it) }.filter { it.enabled }.forEach { routines.happened(it) } }
        }
    }
}
