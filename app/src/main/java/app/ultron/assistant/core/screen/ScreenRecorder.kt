package app.ultron.assistant.core.screen

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Singleton
class ScreenRecording @Inject constructor() { val running = MutableStateFlow(false) }

/** Android asks the user every single time, and this window only shows that question. */
class ScreenRecordActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        val data = answer.data
        if (answer.resultCode == RESULT_OK && data != null) ContextCompat.startForegroundService(this, ScreenRecordService.start(this, data, intent.getIntExtra(SECONDS, 0)))
        finish()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) ask.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
    companion object {
        private const val SECONDS = "seconds"
        fun intent(context: Context, seconds: Int): Intent = Intent(context, ScreenRecordActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(SECONDS, seconds)
    }
}

/** Records the picture of the screen, without sound, into Movies. It ends by itself on a screen with a password, a login or a payment. */
@AndroidEntryPoint
class ScreenRecordService : Service() {
    @Inject lateinit var recording: ScreenRecording
    @Inject lateinit var screen: Screen
    @Inject lateinit var control: ScreenControl
    @Inject @MainScope lateinit var scope: CoroutineScope
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var output: ParcelFileDescriptor? = null
    private var file: Uri? = null
    private val jobs = mutableListOf<Job>()

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || intent == null) stopSelf() else if (recorder == null) {
            val works = try { begin(intent) } catch (problem: Exception) { ErrorLog.note("screen recording", problem); false }
            recording.running.value = works
            if (!works) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent): Boolean {
        val words = inAppLanguage()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("recording", words.getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, ScreenRecordService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(words, "recording").setSmallIcon(R.drawable.ic_mic).setContentTitle(words.getString(R.string.screen_recording)).setContentIntent(openApp(this)).setOngoing(true).setUsesChronometer(true).addAction(0, words.getString(R.string.ring_stop), stop).build()
        ServiceCompat.startForeground(this, 21, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        if (blocked()) return false

        val data = IntentCompat.getParcelableExtra(intent, DATA, Intent::class.java) ?: return false
        val projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(android.app.Activity.RESULT_OK, data) ?: return false
        this.projection = projection
        // The user can also end it with Android's own button, or by locking the phone.
        projection.registerCallback(object : MediaProjection.Callback() { override fun onStop() = stopSelf() }, Handler(Looper.getMainLooper()))
        val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        // Encoders want even numbers, and a smaller picture keeps the file small.
        val scale = minOf(1f, 1_920f / maxOf(bounds.width(), bounds.height()))
        val width = (bounds.width() * scale).toInt() / 16 * 16; val height = (bounds.height() * scale).toInt() / 16 * 16
        val name = "Ultron " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss", Locale.ROOT))
        val uri = contentResolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4"); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4"); put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES); put(MediaStore.Video.Media.IS_PENDING, 1)
        }) ?: return false
        file = uri
        val out = contentResolver.openFileDescriptor(uri, "w") ?: return false
        output = out
        val recorder = MediaRecorder(this).also { this.recorder = it }.apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(width, height); setVideoFrameRate(30); setVideoEncodingBitRate(6_000_000)
            setOutputFile(out.fileDescriptor)
            prepare()
        }
        display = projection.createVirtualDisplay("Ultron", width, height, resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, recorder.surface, null, null)
        recorder.start()
        val seconds = intent.getIntExtra(SECONDS, 0).takeIf { it > 0 } ?: LONGEST
        jobs += scope.launch { delay(seconds * 1_000L); stopSelf() }
        jobs += scope.launch { control.changes.collect { if (blocked()) stopSelf() } }
        // A login can appear inside the same window, and Android does not report that.
        jobs += scope.launch { while (true) { delay(1_000); if (blocked()) stopSelf() } }
        return true
    }

    private fun blocked() = screen.glance()?.let { Safety.screen(it, packageName) }.let { it == Block.SECRET || it == Block.MONEY }

    override fun onDestroy() {
        jobs.forEach(Job::cancel)
        val saved = recorder != null && runCatching { recorder?.stop() }.isSuccess
        display?.release(); recorder?.release(); output?.close(); projection?.stop()
        file?.let { if (saved) contentResolver.update(it, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) else contentResolver.delete(it, null, null) }
        recording.running.value = false
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"; private const val DATA = "data"; private const val SECONDS = "seconds"
        const val LONGEST = 600
        fun start(context: Context, data: Intent, seconds: Int): Intent = Intent(context, ScreenRecordService::class.java).putExtra(DATA, data).putExtra(SECONDS, seconds)
        fun stop(context: Context) { context.stopService(Intent(context, ScreenRecordService::class.java)) }
    }
}
