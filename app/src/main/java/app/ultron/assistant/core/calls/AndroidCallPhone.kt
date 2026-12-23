package app.ultron.assistant.core.calls

import app.ultron.assistant.core.dictation.spot
import app.ultron.assistant.core.messages.everything
import kotlinx.coroutines.delay
import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.core.content.edit
import androidx.core.os.BundleCompat
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.phone.ScreenControl
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidCallPhone @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl) : CallPhone {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val file = context.getSharedPreferences("ringing", Context.MODE_PRIVATE)
    private class Buttons(val ring: Ring, val type: Int, val answer: PendingIntent?, val decline: PendingIntent?)
    @Volatile private var now: Buttons? = null

    // If Android closed the app while a call was ringing, the ringtone would stay quiet for ever.
    init { if (audio.mode != AudioManager.MODE_RINGTONE) loud() }

    /** The ringing call among the notifications. An outgoing or running call also has a notification, but is not "incoming". */
    fun find(all: Array<StatusBarNotification>): Ring? {
        going = all.filter { it.packageName != context.packageName && it.notification.category == Notification.CATEGORY_CALL }.firstOrNull { it.notification.extras.getInt(Notification.EXTRA_CALL_TYPE, 0) != Notification.CallStyle.CALL_TYPE_INCOMING }
        now = all.filter { it.packageName != context.packageName && it.notification.category == Notification.CATEGORY_CALL }.firstNotNullOfOrNull { item ->
            val extras = item.notification.extras
            val type = extras.getInt(Notification.EXTRA_CALL_TYPE, 0)
            if (type != 0 && type != Notification.CallStyle.CALL_TYPE_INCOMING) return@firstNotNullOfOrNull null
            fun intent(key: String) = BundleCompat.getParcelable(extras, key, PendingIntent::class.java)
            val who = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            Buttons(Ring(item.key, item.packageName, who), type, intent(Notification.EXTRA_ANSWER_INTENT), intent(Notification.EXTRA_DECLINE_INTENT))
        }
        return now?.ring
    }

    override fun ringing() = when (audio.mode) {
        AudioManager.MODE_RINGTONE -> true
        // Some chat apps ring by themselves, without telling Android.
        AudioManager.MODE_NORMAL -> now?.type == Notification.CallStyle.CALL_TYPE_INCOMING
        else -> false
    }

    /** The notification of a call that is going on. */
    @Volatile private var going: StatusBarNotification? = null

    override fun active() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION

    override suspend fun press(button: CallButton, on: Boolean): Pressed {
        val item = going
        // Android says for sure whether the microphone or the speaker is on.
        @Suppress("DEPRECATION")
        val now = when (button) { CallButton.MUTE -> audio.isMicrophoneMute.takeIf { it }; CallButton.SPEAKER -> audio.isSpeakerphoneOn; CallButton.HOLD -> null }
        if (now == on) return Pressed.ALREADY
        item?.notification?.actions?.filter { it.remoteInputs.isNullOrEmpty() && button.fits(it.title?.toString().orEmpty()) }?.singleOrNull()?.let { action ->
            val lit = now ?: button.isOn(action.title.toString())
            if (lit == on) return Pressed.ALREADY
            // A press only switches, so "off" is pressed only when it is certainly on.
            if ((on || lit == true) && action.actionIntent?.press() == true) return Pressed.DONE
        }
        val dialer = context.getSystemService(TelecomManager::class.java).defaultDialerPackage
        val apps = setOfNotNull(dialer, item?.packageName, "com.samsung.android.incallui", "com.android.incallui")
        fun nodes() = control.root?.takeIf { it.packageName?.toString() in apps }?.everything().orEmpty()
        if (button.find(nodes().map { it.spot() }) == null) {
            item?.notification?.contentIntent?.press()
            repeat(12) { if (button.find(nodes().map { it.spot() }) == null) delay(250) }
        }
        val all = nodes(); val spot = button.find(all.map { it.spot() }) ?: return Pressed.NOT_FOUND
        val node = all.first { it.spot() == spot }
        val lit = now ?: if (node.isCheckable) node.isChecked else if (node.isSelected) true else button.isOn(spot.label)
        if (lit == on) return Pressed.ALREADY
        if (!on && lit != true) return Pressed.UNSURE
        return if (control.press(node)) Pressed.DONE else Pressed.NOT_FOUND
    }

    override fun headphones() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in WORN }

    override fun quieter(off: Boolean) {
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        if (!file.contains("volume")) file.edit(commit = true) { putInt("volume", audio.getStreamVolume(AudioManager.STREAM_RING)) }
        // Zero is "silent mode", and Android asks for the Do Not Disturb permission for that.
        try { audio.setStreamVolume(AudioManager.STREAM_RING, if (off) 0 else 1, 0) } catch (_: SecurityException) { audio.setStreamVolume(AudioManager.STREAM_RING, 1, 0) }
    }

    override fun loud() {
        val before = file.getInt("volume", -1)
        if (before >= 0) try { audio.setStreamVolume(AudioManager.STREAM_RING, before, 0) } catch (_: SecurityException) { return }
        file.edit(commit = true) { remove("volume") }
    }

    private fun chat() = now?.takeIf { ChatApp.of(it.ring.app) != null }

    override fun answer(): Boolean = chat()?.answer?.press() ?: control.global(AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK)

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION") // Android offers nothing newer to an app that is not the dialer.
    override fun decline(): Boolean? {
        now?.decline?.let { if (it.press()) return true }
        if (chat() != null) return false
        if (context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return null
        return context.getSystemService(TelecomManager::class.java).endCall()
    }

    /** The button that the app itself put into its notification. */
    private fun PendingIntent.press(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            send(context, 0, null, null, null, null, ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle())
        } else send()
        true
    } catch (_: PendingIntent.CanceledException) { false }

    private companion object {
        val WORN = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}
