package app.ultron.assistant.core.phone

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.names.NameMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay

enum class Linked { DONE, /** The page is open and the user taps there. */ PAGE, OFF, NO }
data class PairedDevice(val name: String, val kind: String)

/**
 * Android lets only the system, or an app that is tied to the device from Android 17, connect it. So Ultron opens the phone's
 * Bluetooth page and taps the name there. It never pairs and never forgets a device.
 */
class PairedDevices @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    fun all(): List<PairedDevice> = try {
        adapter?.bondedDevices.orEmpty().mapNotNull { one ->
            val kind = when (one.bluetoothClass?.deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO, BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "car רכב אוטו"
                BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER, BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO, BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "speaker רמקול"
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES, BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> "headphones earbuds buds אוזניות"
                else -> ""
            }
            (one.alias ?: one.name)?.let { PairedDevice(it, kind) }
        }
    } catch (_: SecurityException) { emptyList() }

    fun find(said: String): List<PairedDevice> {
        val plain = said.lowercase().removePrefix("the ").removePrefix("my ").removeSuffix(" שלי").trim()
        val all = all()
        return NameMatcher.find(plain, all) { listOf(it.name) }.ifEmpty { all.filter { one -> one.kind.split(' ').filter(String::isNotEmpty).any { it in plain } } }
    }

    fun connected(name: String) = context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.productName?.toString().equals(name, true) }

    suspend fun switch(device: PairedDevice, on: Boolean): Linked {
        if (adapter?.isEnabled != true) return Linked.OFF
        if (connected(device.name) == on) return Linked.DONE
        if (!context.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) return Linked.NO
        // Disconnecting has a different place on every phone, so there the user taps.
        if (!on || !control.ready) return Linked.PAGE
        for (i in 0 until 8) {
            delay(500)
            val root = control.root?.takeIf { it.packageName?.toString()?.contains("settings") == true } ?: continue
            val row = root.findAccessibilityNodeInfosByText(device.name).firstOrNull { it.text?.toString().equals(device.name, true) } ?: continue
            val button = generateSequence(row) { it.parent }.take(5).firstOrNull(AccessibilityNodeInfo::isClickable) ?: return Linked.PAGE
            if (!control.press(button)) return Linked.PAGE
            repeat(12) { delay(700); if (connected(device.name)) return Linked.DONE }
            return Linked.PAGE
        }
        return Linked.PAGE
    }
}

/** Which installed apps can do something. Only what Android itself knows about them, and a few well known names. */
object AppAbility {
    private class Skill(words: String, val intent: () -> Intent?, val category: Int? = null) { val said = Regex(words, RegexOption.IGNORE_CASE) }
    private fun view(type: String) = Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://app.ultron/file"), type)
    private fun link(address: String) = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(address))
    private val SKILLS = listOf(
        Skill("pdf", { view("application/pdf") }), Skill("spreadsheet|excel|גיליונ|אקסל", { view("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }), Skill("document|word|מסמכ|וורד", { view("application/vnd.openxmlformats-officedocument.wordprocessingml.document") }),
        Skill("presentation|powerpoint|slides|מצגת|מצגות", { view("application/vnd.openxmlformats-officedocument.presentationml.presentation") }), Skill("zip|זיפ|מכווצ", { view("application/zip") }), Skill("e-?mail|mail|אימייל|מייל|דוא", { Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")) }),
        Skill("navigat|maps?|directions|ניווט|לנווט|מפות|מפה", { link("geo:0,0") }), Skill("brows|website|web|אתרים|אתר|גלוש|גליש", { link("https://example.com") }), Skill("sms|text message|סמס|הודעות טקסט", { Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")) }),
        Skill("video|סרטונ|וידאו|סרטים", { view("video/mp4") }, android.content.pm.ApplicationInfo.CATEGORY_VIDEO), Skill("music|songs?|audio|מוזיקה|שירים|לנגן", { view("audio/mpeg") }, android.content.pm.ApplicationInfo.CATEGORY_AUDIO),
        Skill("photo|picture|image|edit|תמונ", { Intent(Intent.ACTION_EDIT).setDataAndType(android.net.Uri.parse("content://app.ultron/file"), "image/jpeg") }, android.content.pm.ApplicationInfo.CATEGORY_IMAGE), Skill("camera|לצלם|מצלמ", { Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) }),
        Skill("games?|משחק", { null }, android.content.pm.ApplicationInfo.CATEGORY_GAME), Skill("news|חדשות", { null }, android.content.pm.ApplicationInfo.CATEGORY_NEWS), Skill("social|רשת חברתית|רשתות", { null }, android.content.pm.ApplicationInfo.CATEGORY_SOCIAL), Skill("alarm|שעון מעורר", { Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS) }),
    )
    /** Package names, or null when Ultron does not know what is meant. */
    fun find(context: Context, said: String, installed: List<String>): List<String>? {
        val skill = SKILLS.firstOrNull { it.said.containsMatchIn(said) } ?: return null
        val packages = context.packageManager
        val able = skill.intent()?.let { packages.queryIntentActivities(it, android.content.pm.PackageManager.MATCH_ALL).map { found -> found.activityInfo.packageName } }.orEmpty().toSet()
        return installed.filter { id -> id in able || skill.category != null && runCatching { packages.getApplicationInfo(id, 0).category }.getOrNull() == skill.category }
    }
}
