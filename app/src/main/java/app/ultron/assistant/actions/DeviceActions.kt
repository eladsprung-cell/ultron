package app.ultron.assistant.actions

import android.net.wifi.WifiManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.know.WordPlay
import app.ultron.assistant.core.phone.PhoneSound
import app.ultron.assistant.core.phone.Recording
import app.ultron.assistant.core.phone.RecorderService
import app.ultron.assistant.core.phone.Torch
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.math.roundToInt

/** Flashlight, volume, brightness, ringer and recording. */
class DeviceActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val torch: Torch,
    private val sound: PhoneSound,
    private val recording: Recording,
) : ActionGroup {
    private val TorchBusy = failed("הפנס לא זמין. אולי אפליקציה אחרת משתמשת במצלמה.", "The flashlight is not available. Another app may be using the camera.")
    private val percent = number("percent", "אחוזים, 0 עד 100", "Percent, 0 to 100")
    private val stream = text("stream", "סוג הצליל", "One of: media, ring, alarm, call, notification", required = false)
    private val settingsNeeded = setOf(AppPermission.SYSTEM_SETTINGS)
    private val ringerNeeded = setOf(AppPermission.DO_NOT_DISTURB)

    private fun volume(now: Int) = done("עוצמת הקול $now אחוז.", "Volume is $now percent.")

    private fun system(name: String, value: Int) = Settings.System.putInt(context.contentResolver, name, value)
    private fun brightness() = (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 2.55f).roundToInt()
    private fun setBrightness(percent: Int): ActionResult {
        val wanted = percent.coerceIn(0, 100)
        // Automatic brightness would change it back at once.
        system(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        system(Settings.System.SCREEN_BRIGHTNESS, (wanted * 2.55f).roundToInt().coerceAtLeast(1))
        return done("הבהירות $wanted אחוז.", "Brightness is $wanted percent.")
    }

    override val actions: List<UltronAction> = listOf(
        action("flashlight_on", "הדלקת הפנס", "Turns the flashlight on", number("seconds", "לכמה שניות", "Turns itself off after this many seconds. Leave it out to keep it on", required = false)) { arguments ->
            val seconds = arguments.numberOrNull("seconds")?.toInt()
            if (seconds == null) { if (torch.set(true)) done("הפנס דולק.", "The flashlight is on.") else TorchBusy }
            else if (seconds !in 1..3_600) failed("אפשר עד שעה.", "Up to an hour, please.")
            else if (torch.setFor(seconds)) Say.duration(seconds.toLong()).let { done("הפנס דולק, ויכבה בעוד ${it.hebrew}.", "The flashlight is on, and turns off in ${it.english}.") } else TorchBusy
        },
        action("flashlight_off", "כיבוי הפנס", "Turns the flashlight off") { if (torch.set(false)) done("הפנס כבוי.", "The flashlight is off.") else TorchBusy },
        action("flashlight_signal", "הבהוב בפנס", "Blinks the flashlight a few times, the SOS sign, or a word in Morse code", flag("sos", "אות SOS", "True for the SOS sign", required = false), text("text", "מילה", "A short word to blink in Morse code", required = false)) {
            val word = it.textOrNull("text")
            if (word != null) {
                val signs = WordPlay.morse(word)?.takeIf { _ -> word.length <= 12 } ?: return@action failed("במורס אפשר להבהב מילה קצרה, רק אותיות ומספרים.", "In Morse code I can blink a short word, only letters and digits.")
                var shown = true
                try {
                    for (sign in signs) when (sign) {
                        ' ' -> delay(400)
                        '/' -> delay(600)
                        else -> { shown = torch.set(true) && shown; delay(if (sign == '.') 200 else 600); torch.set(false); delay(200) }
                    }
                } finally { torch.set(false) }
                return@action if (shown) done("הבהבתי $word במורס: $signs", "I blinked $word in Morse code: $signs") else TorchBusy
            }
            // SOS in Morse: three short, three long, three short.
            val lights = if (it.values["sos"] == true) listOf(200L, 200L, 200L, 600L, 600L, 600L, 200L, 200L, 200L) else List(5) { 250L }
            var worked = true
            try {
                for (light in lights) { worked = torch.set(true) && worked; delay(light); torch.set(false); delay(200) }
            } finally { torch.set(false) }
            if (worked) done("הבהבתי בפנס.", "I blinked the flashlight.") else TorchBusy
        },
        action("flashlight_toggle", "מצב הפנס", "Turns the flashlight on when it is off, and off when it is on") {
            val on = !torch.isOn
            if (torch.set(on)) (if (on) done("הפנס דולק.", "The flashlight is on.") else done("הפנס כבוי.", "The flashlight is off.")) else TorchBusy
        },
        action("flashlight_level", "עוצמת הפנס", "Sets how strong the flashlight is", percent) { arguments ->
            val wanted = arguments.number("percent").toInt()
            when (if (wanted <= 0) torch.set(false) else torch.setLevel(wanted)) {
                true -> done("עוצמת הפנס $wanted אחוז.", "The flashlight is at $wanted percent.")
                false -> TorchBusy
                null -> failed("הטלפון הזה לא יודע לשנות את עוצמת הפנס.", "This phone cannot change how strong the flashlight is.")
            }
        },
        action("volume_set", "עוצמת הקול באחוזים", "Sets the volume", percent, stream) { volume(sound.setPercent(it.textOrNull("stream"), it.number("percent").toInt())) },
        action("volume_up", "הגברה", "Makes the sound louder", stream) { volume(sound.setPercent(it.textOrNull("stream"), sound.percent(it.textOrNull("stream")) + 15)) },
        action("volume_down", "הנמכה", "Makes the sound quieter", stream) { volume(sound.setPercent(it.textOrNull("stream"), sound.percent(it.textOrNull("stream")) - 15)) },
        action("volume_mute", "השתקת המדיה", "Mutes music and videos") { sound.mute(true); done("השתקתי.", "Muted.") },
        action("volume_unmute", "ביטול ההשתקה", "Unmutes music and videos") { sound.mute(false); done("הקול חזר.", "The sound is back.") },
        action("volume_status", "מה עוצמת הקול", "Tells the media volume") { volume(sound.percent()) },
        action("phone_check", "האם משהו דלוק בטלפון", "Tells if Wi-Fi, Bluetooth or the flashlight is on, or how bright the screen is", text("what", "מה", "wifi, bluetooth, flashlight, ringer or brightness")) {
            fun state(name: LocalizedText, on: Boolean) = done("${name.hebrew} ${if (on) "דלוק" else "כבוי"}.", "${name.english} is ${if (on) "on" else "off"}.")
            when (it.text("what")) {
                "ringer" -> when (context.getSystemService(android.media.AudioManager::class.java).ringerMode) {
                    android.media.AudioManager.RINGER_MODE_SILENT -> done("הטלפון על שקט.", "The phone is on silent.")
                    android.media.AudioManager.RINGER_MODE_VIBRATE -> done("הטלפון על רטט.", "The phone is on vibrate.")
                    else -> done("הצלצול פועל.", "The ringer is on.")
                }
                "wifi" -> state(LocalizedText("ה-Wi-Fi", "Wi-Fi"), context.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled)
                "bluetooth" -> context.getSystemService(BluetoothManager::class.java)?.adapter?.let { radio -> state(LocalizedText("הבלוטות'", "Bluetooth"), radio.isEnabled) } ?: failed("אין בלוטות' בטלפון הזה.", "This phone has no Bluetooth.")
                "flashlight" -> state(LocalizedText("הפנס", "The flashlight"), torch.isOn)
                "brightness" -> brightness().let { percent -> done("הבהירות היא $percent אחוז.", "The brightness is $percent percent.") }
                else -> ActionResult.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand."))
            }
        },
        action("brightness_set", "בהירות באחוזים", "Sets the screen brightness", percent, permissions = settingsNeeded) { setBrightness(it.number("percent").toInt()) },
        action("brightness_up", "הגברת הבהירות", "Makes the screen brighter", permissions = settingsNeeded) { setBrightness(brightness() + 20) },
        action("brightness_down", "הפחתת הבהירות", "Makes the screen darker", permissions = settingsNeeded) { setBrightness(brightness() - 20) },
        action("auto_brightness", "בהירות אוטומטית", "Switches automatic brightness", flag("on", "להפעיל", "true for on"), permissions = settingsNeeded) {
            val on = it.flag("on")
            system(Settings.System.SCREEN_BRIGHTNESS_MODE, if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            if (on) done("הבהירות אוטומטית.", "Brightness is automatic.") else done("הבהירות כבר לא אוטומטית.", "Brightness is no longer automatic.")
        },
        action("auto_rotate", "סיבוב המסך", "Switches automatic screen rotation", flag("on", "להפעיל", "true for on"), permissions = settingsNeeded) {
            val on = it.flag("on")
            system(Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
            if (on) done("המסך יסתובב עם הטלפון.", "The screen will turn with the phone.") else done("המסך לא יסתובב.", "The screen will not turn.")
        },
        action("screen_timeout", "זמן עד כיבוי המסך", "Sets how long the screen stays on", number("seconds", "שניות", "Seconds"), permissions = settingsNeeded) {
            val seconds = it.number("seconds").toLong().coerceIn(15, 3_600)
            system(Settings.System.SCREEN_OFF_TIMEOUT, (seconds * 1_000).toInt())
            Say.duration(seconds).let { said -> done("המסך יכבה אחרי ${said.hebrew}.", "The screen will turn off after ${said.english}.") }
        },
        action("ringer_mode", "שקט, רטט או צלצול", "Sets the ringer", text("mode", "מצב", "One of: silent, vibrate, normal"), permissions = ringerNeeded) {
            val mode = it.text("mode")
            sound.setRinger(mode)
            when (mode) {
                "silent" -> done("הטלפון על שקט.", "The phone is silent.")
                "vibrate" -> done("הטלפון על רטט.", "The phone will vibrate.")
                else -> done("הטלפון יצלצל כרגיל.", "The phone will ring.")
            }
        },
        action("do_not_disturb", "נא לא להפריע", "Switches Do Not Disturb", flag("on", "להפעיל", "true for on"), permissions = ringerNeeded) {
            val on = it.flag("on")
            sound.doNotDisturb(on)
            if (on) done("נא לא להפריע פועל.", "Do Not Disturb is on.") else done("נא לא להפריע כבוי.", "Do Not Disturb is off.")
        },
        action("recording_start", "התחלת הקלטה", "Starts recording sound to the Recordings folder", permissions = setOf(AppPermission.MICROPHONE), unlock = true) {
            if (recording.running.value) return@action failed("כבר יש הקלטה פעילה.", "A recording is already running.")
            recording.started.value = null
            RecorderService.start(context)
            if (withTimeoutOrNull(5_000) { recording.started.filterNotNull().first() } != true) return@action failed("לא הצלחתי להתחיל להקליט. אולי המיקרופון תפוס.", "I could not start recording. The microphone may be busy.")
            done("מקליט. לסיום אומרים \"תעצור את ההקלטה\".", "Recording. Say \"stop recording\" to finish.")
        },
        action("recording_play", "השמעת ההקלטה האחרונה", "Plays the last recording that Ultron made", unlock = true) {
            if (recording.running.value) return@action failed("עכשיו אני מקליט. קודם אומרים \"תעצור את ההקלטה\".", "I am recording now. First say \"stop recording\".")
            val last = withContext(Dispatchers.IO) { RecorderService.last(context) } ?: return@action failed("לא מצאתי הקלטה שלי.", "I found no recording of mine.")
            val player = Intent(Intent.ACTION_VIEW).setDataAndType(last, "audio/mp4").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context.launch(player)) done("זו ההקלטה האחרונה.", "Here is the last recording.") else failed("אין בטלפון אפליקציה שמנגנת את זה.", "No app on this phone plays it.")
        },
        action("recording_stop", "סיום הקלטה", "Stops the recording and saves it") {
            if (!recording.running.value) return@action failed("אין הקלטה פעילה.", "Nothing is being recorded.")
            RecorderService.stop(context)
            done("ההקלטה נשמרה בתיקייה Recordings.", "The recording is saved in the Recordings folder.")
        },
    )
}

/** Answers about the phone itself. */
class StatusActions @Inject constructor(@param:ApplicationContext private val context: Context) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("battery_status", "מצב הסוללה", "Tells how much battery is left and if it is charging") {
            val battery = context.getSystemService(BatteryManager::class.java)
            val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery.isCharging) done("יש $level אחוז סוללה, והטלפון נטען.", "The battery is at $level percent and charging.")
            else done("יש $level אחוז סוללה.", "The battery is at $level percent.")
        },
        action("battery_time_left", "עוד כמה זמן הסוללה תחזיק", "How long the battery should still last, as Android estimates it") {
            val power = context.getSystemService(PowerManager::class.java)
            val left = power.batteryDischargePrediction
            when {
                context.getSystemService(BatteryManager::class.java).isCharging -> done("הטלפון בטעינה עכשיו.", "The phone is charging now.")
                left == null || left.isZero || left.isNegative -> done("הטלפון עוד לא יודע להעריך. כדאי לשאול שוב מאוחר יותר.", "The phone cannot estimate it yet. Ask again later.")
                else -> Say.duration(left.seconds / 60 * 60).let { said -> done("לפי ההערכה של הטלפון, הסוללה תחזיק עוד ${said.hebrew} בערך.", "The phone estimates that the battery will last about ${said.english} more.") }
            }
        },
        action("current_time", "מה השעה", "Tells the time") { Say.time(LocalDateTime.now()).let { done("השעה $it.", "It is $it.") } },
        action("current_date", "מה התאריך", "Tells the day and the date") {
            val now = LocalDateTime.now()
            val day = Say.day(now.dayOfWeek)
            val date = Say.date(now.toLocalDate())
            done("היום ${day.hebrew}, ${date.hebrew} ${now.year}.", "Today is ${day.english}, ${date.english}, ${now.year}.")
        },
        action("storage_status", "כמה מקום פנוי", "Tells how much storage is free") {
            val disk = StatFs(Environment.getDataDirectory().path)
            val free = Formatter.formatShortFileSize(context, disk.availableBytes)
            val total = Formatter.formatShortFileSize(context, disk.totalBytes)
            done("פנויים $free מתוך $total.", "$free of $total are free.")
        },
        action("connection_status", "מצב החיבור לאינטרנט", "Tells if the phone is online and how") {
            val network = context.getSystemService(ConnectivityManager::class.java)
            val abilities = network.getNetworkCapabilities(network.activeNetwork)
            when {
                abilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true -> done("אין כרגע חיבור לאינטרנט.", "There is no internet connection right now.")
                abilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> done("הטלפון מחובר לאינטרנט דרך Wi-Fi.", "The phone is online through Wi-Fi.")
                abilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> done("הטלפון מחובר לאינטרנט הסלולרי.", "The phone is online through mobile data.")
                else -> done("הטלפון מחובר לאינטרנט.", "The phone is online.")
            }
        },
        action("device_info", "איזה טלפון זה", "Tells the phone model and the Android version") {
            val phone = "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}"
            ActionResult.Done(LocalizedText("זה $phone עם אנדרואיד ${Build.VERSION.RELEASE}.", "This is a $phone with Android ${Build.VERSION.RELEASE}."))
        },
    )
}
