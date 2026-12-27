package app.ultron.assistant.core.wake

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.wake.WakeWindow
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

fun isDefaultAssistant(context: Context): Boolean =
    VoiceInteractionService.isActiveService(context, ComponentName(context, UltronAssistantService::class.java))

/**
 * Runs after a restart, after an update, and every half hour while the wake word is on. Android does
 * not allow an ordinary app to open the microphone from here, so it asks for one tap instead.
 */
@AndroidEntryPoint
class WakeReceiver : BroadcastReceiver() {
    @Inject lateinit var wake: Wake
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var screen: ScreenControl
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch {
            try {
                if (settings.current().wakeOn && !wake.status.value.running) {
                    schedule(context)
                    val reason = if (intent.action == Intent.ACTION_BOOT_COMPLETED) R.string.wake_after_restart else R.string.wake_stopped_by_android
                    // Android starts these two by itself, and each of them starts the wake word when it is ready.
                    val allowed = isDefaultAssistant(context) || screen.ready
                    if (!allowed || !wake.start()) wake.askToStart(reason)
                }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        /** Notices when the system closed the service. Need not be exact, so it can wait for the phone to be awake. */
        fun schedule(context: Context) = context.getSystemService(AlarmManager::class.java).setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HALF_HOUR, AlarmManager.INTERVAL_HALF_HOUR,
            pending(context),
        )

        fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(pending(context))

        private fun pending(context: Context) =
            PendingIntent.getBroadcast(context, 0, Intent(context, WakeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    }
}

/**
 * Makes Ultron available as the phone's digital assistant. Android keeps this service alive and lets
 * its app use the microphone from the background, so the wake word can come back by itself.
 */
@AndroidEntryPoint
class UltronAssistantService : VoiceInteractionService() {
    @Inject lateinit var wake: Wake
    @Inject lateinit var settings: SettingsStore
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReady() {
        super.onReady()
        wake.assistantReady()
        scope.launch {
            if (settings.current().wakeOn && !wake.start()) wake.askToStart(R.string.wake_after_restart)
        }
    }

    override fun onShutdown() {
        wake.assistantGone()
        super.onShutdown()
    }
}

/** Opens Ultron when the user holds the power button or swipes from a corner, whichever the phone uses. */
@AndroidEntryPoint
class UltronSessionService : VoiceInteractionSessionService() {
    @Inject lateinit var wakeWindow: WakeWindow

    override fun onNewSession(args: Bundle?): VoiceInteractionSession = object : VoiceInteractionSession(this) {
        override fun onPrepareShow(args: Bundle?, showFlags: Int) = setUiEnabled(false)
        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            wakeWindow.wake(feed = null) { intent -> startAssistantActivity(intent) }
            hide()
        }
    }
}

/** The settings screen where the digital assistant is chosen. */
fun assistantSettings() = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
