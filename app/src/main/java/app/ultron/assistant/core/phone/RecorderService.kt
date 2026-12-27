package app.ultron.assistant.core.phone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Tells the rest of the app whether a recording is running, since only the service really knows. */
@Singleton
class Recording @Inject constructor() {
    val running = MutableStateFlow(false)
    /** How the last start ended, or null while nobody knows yet. */
    val started = MutableStateFlow<Boolean?>(null)
}

/** Records the microphone into the phone's Recordings folder. A notification shows it the whole time. */
@AndroidEntryPoint
class RecorderService : Service() {
    @Inject lateinit var recording: Recording
    private var recorder: MediaRecorder? = null
    private var file: Uri? = null
    private var output: ParcelFileDescriptor? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) stopSelf() else if (recorder == null) {
            // The microphone may be busy, or the phone full. That must not close the app.
            val works = try { start() } catch (problem: Exception) { ErrorLog.note("recording", problem); false }
            recording.running.value = works
            recording.started.value = works
            if (!works) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(): Boolean {
        val context = inAppLanguage()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("recording", context.getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(this, 0, Intent(this, RecorderService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, "recording")
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.recording_running))
            .setContentIntent(openApp(this))
            .setOngoing(true)
            .setUsesChronometer(true)
            .addAction(0, context.getString(R.string.ring_stop), stop)
            .build()
        ServiceCompat.startForeground(this, 8, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)

        val name = "Ultron " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss"))
        val uri = contentResolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.m4a")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RECORDINGS)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            },
        ) ?: return false
        file = uri
        output = contentResolver.openFileDescriptor(uri, "w")
        MediaRecorder(this).also { recorder = it }.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128_000)
            setAudioSamplingRate(44_100)
            setOutputFile(output!!.fileDescriptor)
            prepare()
            start()
        }
        return true
    }

    override fun onDestroy() {
        val uri = file
        // stop() throws when nothing was recorded yet. That file would be broken, so it goes.
        val saved = recorder != null && runCatching { recorder?.stop() }.isSuccess
        recorder?.release()
        output?.close()
        if (uri != null) {
            if (saved) contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            else contentResolver.delete(uri, null, null)
        }
        recording.running.value = false
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        /** Without any permission Android shows an app only the sound files that it made itself. */
        fun last(context: Context): Uri? {
            val all = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val mine = "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE 'Ultron %' AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE '${Environment.DIRECTORY_RECORDINGS}%'"
            return context.contentResolver.query(all, arrayOf(MediaStore.Audio.Media._ID), mine, null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")
                ?.use { if (it.moveToFirst()) android.content.ContentUris.withAppendedId(all, it.getLong(0)) else null }
        }
        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RecorderService::class.java))
        fun stop(context: Context) { context.stopService(Intent(context, RecorderService::class.java)) }
    }
}
