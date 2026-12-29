package app.ultron.assistant.core.schedule

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.Torch
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.ring.RingActivity
import app.ultron.assistant.core.permission.openOverLock
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What rings right now. [items] is empty while only the lost phone is being looked for. */
data class RingState(val items: List<Scheduled> = emptyList(), val findPhone: Boolean = false) {
    val active get() = findPhone || items.isNotEmpty()
}

/** Shared between the service that rings and the screens that show it. */
@Singleton
class Ringing @Inject constructor() {
    val state = MutableStateFlow(RingState())
}

/** Rings, vibrates and, when the phone is lost, flashes. Goes on until someone stops it. */
@AndroidEntryPoint
class RingService : Service() {
    @Inject lateinit var ringing: Ringing
    @Inject lateinit var scheduler: Scheduler
    @Inject lateinit var notifier: AndroidScheduleNotifier
    @Inject lateinit var torch: Torch
    @Inject @MainScope lateinit var scope: CoroutineScope

    private var player: MediaPlayer? = null
    private var lights: Job? = null
    private var limit: Job? = null
    private var oldVolume: Int? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> stopRinging()
            SNOOZE -> snooze(intent.getLongExtra(EXTRA_MINUTES, 0))
            FIND -> ring(ringing.state.value.copy(findPhone = true))
            RING -> {
                val item = Scheduled(
                    id = intent.getLongExtra(EXTRA_ID, 0),
                    kind = Kind.valueOf(intent.getStringExtra(EXTRA_KIND)!!),
                    label = intent.getStringExtra(AndroidScheduleNotifier.EXTRA_LABEL).orEmpty(),
                    at = System.currentTimeMillis(),
                )
                ring(ringing.state.value.let { it.copy(items = it.items.filter { old -> old.id != item.id } + item) })
            }
            else -> if (!ringing.state.value.active) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ring(state: RingState) {
        ringing.state.value = state
        val context = inAppLanguage()
        val show = PendingIntent.getActivity(
            this, 1, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val item = state.items.lastOrNull()
        val more = item?.let { command(this, SNOOZE, if (it.kind == Kind.TIMER) 1 else SNOOZE_MINUTES) }
        val notification = notifier.ringing(context, item, state.findPhone, show, command(this, STOP), more)
        ServiceCompat.startForeground(this, 7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        openOverLock(Intent(this, RingActivity::class.java))
        if (player == null) startNoise(state.findPhone)
        limit?.cancel()
        // Nobody is there. A phone that rings all day only empties its battery.
        limit = scope.launch { delay(LIMIT_MILLIS); stopRinging() }
    }

    private fun startNoise(findPhone: Boolean) {
        val audio = getSystemService(AudioManager::class.java)
        val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (findPhone && current < loudest) {
            oldVolume = current
            audio.setStreamVolume(AudioManager.STREAM_ALARM, loudest, 0)
        }
        val chosen = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        // The chosen sound may be missing, or not readable before the first unlock.
        player = (if (findPhone) null else open(chosen)) ?: open(Uri.parse("android.resource://$packageName/${R.raw.ring}"))
        player?.start()
        val vibrator = getSystemService(Vibrator::class.java)
        val pulse = VibrationEffect.createWaveform(longArrayOf(0, 600, 500), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(pulse, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pulse, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
        if (findPhone) lights = scope.launch { while (true) { torch.set(true); delay(400); torch.set(false); delay(400) } }
    }

    private fun open(sound: Uri?): MediaPlayer? {
        if (sound == null) return null
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            player.setDataSource(this, sound)
            player.isLooping = true
            player.prepare()
            player
        } catch (_: Exception) { // Different phones throw different things for a broken sound file.
            player.release()
            null
        }
    }

    private fun snooze(minutes: Long) {
        val items = ringing.state.value.items
        stopRinging()
        // The button shows the time of the last item. When a timer and an alarm ring together, each keeps its own kind of snooze.
        val mixed = items.map { it.kind == Kind.TIMER }.distinct().size > 1
        scope.launch {
            items.forEach { item ->
                // A length the user said is kept. Only the button's default changes by kind.
                val wait = if (!mixed || (minutes != 1L && minutes != SNOOZE_MINUTES)) minutes else if (item.kind == Kind.TIMER) 1L else SNOOZE_MINUTES
                if (item.kind == Kind.TIMER) scheduler.startTimer(wait * 60, item.label)
                else scheduler.find(item.id)?.let { scheduler.snooze(it, wait) }
            }
        }
    }

    private fun stopRinging() {
        ringing.state.value = RingState()
        limit?.cancel()
        player?.release()
        player = null
        getSystemService(Vibrator::class.java).cancel()
        if (lights != null) {
            lights?.cancel()
            lights = null
            torch.set(false)
        }
        oldVolume?.let { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, it, 0) }
        oldVolume = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (player != null) stopRinging()
        super.onDestroy()
    }

    companion object {
        const val SNOOZE_MINUTES = 10L
        private const val LIMIT_MILLIS = 10 * 60_000L
        private const val RING = "ring"
        private const val STOP = "stop"
        private const val SNOOZE = "snooze"
        private const val FIND = "find"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_MINUTES = "minutes"

        fun intent(context: Context, item: Scheduled): Intent = Intent(context, RingService::class.java).setAction(RING)
            .putExtra(EXTRA_ID, item.id).putExtra(EXTRA_KIND, item.kind.name).putExtra(AndroidScheduleNotifier.EXTRA_LABEL, item.label)

        fun find(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RingService::class.java).setAction(FIND))
        fun stop(context: Context) { context.startService(Intent(context, RingService::class.java).setAction(STOP)) }
        fun snooze(context: Context, minutes: Long) {
            context.startService(Intent(context, RingService::class.java).setAction(SNOOZE).putExtra(EXTRA_MINUTES, minutes))
        }

        private fun command(context: Context, action: String, minutes: Long = 0) = PendingIntent.getService(
            context, action.hashCode(), Intent(context, RingService::class.java).setAction(action).putExtra(EXTRA_MINUTES, minutes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

