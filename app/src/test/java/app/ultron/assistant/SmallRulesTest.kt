package app.ultron.assistant

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.core.calls.AndroidCallPhone
import app.ultron.assistant.core.looks.AppIcon
import app.ultron.assistant.core.looks.Holiday
import app.ultron.assistant.core.looks.Icon
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.OwnVoice
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The icon, an own voice and a ringing call: what can be checked without a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SmallRulesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `every holiday has an icon, and every icon has its place in the manifest`() {
        Holiday.entries.forEach { Icon.valueOf(it.name) }
        val manifest = File("src/main/AndroidManifest.xml").readText()
        Icon.entries.forEach { assertTrue(it.name, "android:name=\".${it.alias}\"" in manifest) }
        val on = UltronSettings(iconFollows = true, birthday = "12-23", holidayLooks = false)
        assertEquals(Icon.BIRTHDAY, AppIcon.wanted(on, LocalDate.of(2026, 12, 23)))
        assertEquals(Icon.NORMAL, AppIcon.wanted(on, LocalDate.of(2026, 12, 24)))
        assertEquals(Icon.NORMAL, AppIcon.wanted(on.copy(iconFollows = false), LocalDate.of(2026, 12, 23)))
        assertEquals(Icon.HANUKKAH, AppIcon.wanted(on, LocalDate.of(2026, 12, 5)))
    }

    private fun open(vararg files: Pair<String, String>): OwnVoice.Opened {
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip -> files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() } } }.toByteArray()
        val uri = Uri.parse("content://x/voice.zip"); shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(zip))
        val voice = OwnVoice(context)
        return runBlocking { voice.open(uri) }.also { assertNull(voice.name.value); assertFalse(File(context.filesDir, "own_voice_new").exists()) }
    }

    private fun about(language: String = "en") = "voice.json" to """{"ultron_voice":1,"name":"Dana","language":"$language"}"""
    private val parts = listOf("model.onnx", "tokens.txt", "espeak-ng-data/phondata", "espeak-ng-data/phontab", "espeak-ng-data/phonindex", "espeak-ng-data/en_dict").map { it to "x" }.toTypedArray()

    /** The voice library asks for exactly this method, and closes the whole app when it is missing. */
    @Test fun `the voice library finds what takes the sound`() = assertEquals(Class.forName("java.lang.Integer"), Class.forName("app.ultron.assistant.core.speech.OwnVoice\$Pieces").getDeclaredMethod("invoke", FloatArray::class.java).returnType)

    @Test fun `an own voice opens only when it is complete, and a file cannot leave its folder`() {
        assertEquals("another language", OwnVoice.Opened.NOT_A_VOICE, open(about(language = "he"), *parts))
        assertEquals("a part is missing", OwnVoice.Opened.NOT_A_VOICE, open(about()))
        assertEquals(OwnVoice.Opened.NOT_A_VOICE, open("voice.json" to "nonsense", *parts))
        assertEquals(OwnVoice.Opened.NOT_A_VOICE, open())
        assertEquals("a copied voice needs its own parts", OwnVoice.Opened.NOT_A_VOICE, open("voice.json" to """{"ultron_voice":1,"name":"Dana","language":"en","kind":"copied"}""", *parts, "reference.wav" to "x"))
        for (name in listOf("../evil.txt", "espeak-ng-data/../../evil.txt", "/evil.txt", "other.sh")) assertEquals(name, OwnVoice.Opened.NOT_A_VOICE, open(about(), *parts, name to "x"))
        assertFalse(File(context.filesDir.parentFile, "evil.txt").exists()); assertFalse(File(context.filesDir, "evil.txt").exists())
    }

    private val press get() = PendingIntent.getBroadcast(context, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE)
    private fun posted(app: String, style: Notification.CallStyle?, category: String? = Notification.CATEGORY_CALL): StatusBarNotification {
        val built = Notification.Builder(context, "c").setSmallIcon(android.R.drawable.ic_menu_call).setContentTitle("Mom").setCategory(category).apply { if (style != null) setStyle(style) }.build()
        return StatusBarNotification(app, app, 1, null, 1, 0, 0, built, Process.myUserHandle(), 0)
    }

    @Test fun `only an incoming call rings, never one that is going on or a message`() {
        val mom = Person.Builder().setName("Mom").build(); val audio = context.getSystemService(AudioManager::class.java)
        val phone = AndroidCallPhone(context, app.ultron.assistant.core.phone.ScreenControl())
        val incoming = posted("com.whatsapp", Notification.CallStyle.forIncomingCall(mom, press, press)); val running = posted("com.whatsapp", Notification.CallStyle.forOngoingCall(mom, press))
        assertEquals("com.whatsapp", phone.find(arrayOf(running, incoming))?.app); assertTrue(phone.ringing())
        audio.mode = AudioManager.MODE_IN_COMMUNICATION; assertFalse("talking", phone.ringing()); assertTrue(phone.active()); audio.mode = AudioManager.MODE_NORMAL
        assertNull(phone.find(arrayOf(running))); assertFalse(phone.ringing())
        assertNull(phone.find(arrayOf(posted("com.whatsapp", null, Notification.CATEGORY_MESSAGE)))); assertNull("Ultron's own", phone.find(arrayOf(posted(context.packageName, null))))
    }

    @Test fun `the ringtone comes back to what it was, also after Android closed the app`() {
        val audio = context.getSystemService(AudioManager::class.java); val control = app.ultron.assistant.core.phone.ScreenControl()
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL; audio.setStreamVolume(AudioManager.STREAM_RING, 5, 0)
        val phone = AndroidCallPhone(context, control)
        phone.quieter(off = false); phone.quieter(off = false); assertEquals(1, audio.getStreamVolume(AudioManager.STREAM_RING))
        phone.loud(); assertEquals(5, audio.getStreamVolume(AudioManager.STREAM_RING))
        phone.quieter(off = false); AndroidCallPhone(context, control); assertEquals(5, audio.getStreamVolume(AudioManager.STREAM_RING))
    }
}
