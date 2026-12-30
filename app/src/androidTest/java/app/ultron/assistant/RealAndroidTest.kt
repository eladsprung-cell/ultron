package app.ultron.assistant

import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.provider.ContactsContract
import android.util.Log
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.platform.app.InstrumentationRegistry
import app.ultron.assistant.core.command.examples
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.phone.whatsAppRows
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.isStopWord
import app.ultron.assistant.ui.nav.ALL_SCREENS
import app.ultron.assistant.ui.wake.WakeActivity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Runs inside a real Android system. The other tests run on desktop Java, which hid that 1.0.1 closed
 * at the first command. An error in the engine closes the app, and then these tests fail.
 */
class RealAndroidTest {
    private val android = InstrumentationRegistry.getInstrumentation()
    private val app = android.targetContext.applicationContext as UltronApplication
    private fun <T> main(block: () -> T): T { if (Looper.getMainLooper().isCurrentThread) return block(); var value: Result<T>? = null; android.runOnMainSync { value = runCatching(block) }; return value!!.getOrThrow() }
    private val engine = main { app.engine.get() }

    /** Says it the way the wake word window does, and returns the answer. */
    private fun say(sentence: String, seconds: Int = 120): String {
        main { engine.open(null); engine.send(sentence, spoken = true) }
        val end = System.currentTimeMillis() + seconds * 1_000
        while (System.currentTimeMillis() < end) {
            val state = engine.state.value
            state.question?.let { question -> main { engine.answerQuestion(null) }; Log.i(TAG, "$sentence ? ${question.text.english}") }
            state.reply?.let { Log.i(TAG, "$sentence > $it"); return it }
            Thread.sleep(20)
        }
        error("No answer: $sentence")
    }

    /** A slow emulator needs minutes for what a phone does in a second or two. */
    @Before fun commandsAreLoaded() {
        val start = System.currentTimeMillis()
        runBlocking { withTimeout(900_000) { app.commands.warm() } }
        Log.i(TAG, "commands loaded after ${System.currentTimeMillis() - start} ms")
    }

    /** sherpa-onnx looks for it by name, and Android closes the app when it is missing. */
    @Test fun ownVoiceTakesTheSound() { org.junit.Assert.assertEquals(Class.forName("java.lang.Integer"), Class.forName("app.ultron.assistant.core.speech.OwnVoice\$Pieces").getDeclaredMethod("invoke", FloatArray::class.java).returnType) }

    @Test fun a_spoken_sentence_is_answered_in_the_wake_window() {
        android.targetContext.startActivity(WakeActivity.intent(android.targetContext, WakeActivity.TYPE))
        for (sentence in listOf("What time is it", "מה השעה", "Set a timer for 5 minutes", "תדליק את הפנס", "How much is 17 plus 28", "tabata", "stop the workout", "Tell me about the sea", "ספר לי על הים")) assertTrue(sentence, say(sentence, 90).isNotBlank())
    }

    /** `-e part 0 -e parts 3` runs a third of them. */
    @Test fun every_command_is_answered() {
        val options = InstrumentationRegistry.getArguments()
        val parts = options.getString("parts", "1").toInt()
        val part = options.getString("part", "0").toInt()
        val commands = app.commands
        val actions = commands.phrases.map { it.action }.distinct().filter { it != "kids_on" }.filterIndexed { i, _ -> i % parts == part }
        val broken = actions.flatMap { id -> Language.entries.mapNotNull { language -> commands.examples(id, language).firstOrNull()?.let { id to it } } }
            // "Stop" alone is done without an answer. ChatEngineTest checks what it does.
            .filter { (_, sentence) -> !isStopWord(sentence) || run { main { engine.open(null); engine.send(sentence, spoken = true) }; Thread.sleep(500); engine.state.value.failed } }
            .filter { (_, sentence) -> isStopWord(sentence) || say(sentence).let { it.startsWith("Something went wrong") || it.startsWith("משהו השתבש") } }
        assertEquals(emptyList<Any>(), broken)
    }

    /** WhatsApp itself is not here, but the row that it writes for a call is read from Android's real contacts. */
    @Test fun a_whatsapp_call_is_found_in_the_contacts() {
        for (permission in listOf("READ_CONTACTS", "WRITE_CONTACTS")) android.uiAutomation.grantRuntimePermission(app.packageName, "android.permission.$permission")
        val resolver = app.contentResolver
        val person = checkNotNull(resolver.insert(ContactsContract.RawContacts.CONTENT_URI, ContentValues()))
        fun row(type: String, value: String) = checkNotNull(resolver.insert(ContactsContract.Data.CONTENT_URI, ContentValues().apply {
            put(ContactsContract.Data.RAW_CONTACT_ID, ContentUris.parseId(person)); put(ContactsContract.Data.MIMETYPE, type); put(ContactsContract.Data.DATA1, value)
        }))
        try {
            row(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE, "Zorba Test")
            val call = row("vnd.android.cursor.item/vnd.com.whatsapp.voip.call", "972500000000@s.whatsapp.net")
            val found = app.whatsAppRows(video = false).single { it.name == "Zorba Test" }
            assertEquals(ContentUris.parseId(call), found.row)
            assertEquals("972500000000" to "com.whatsapp", found.number to found.app)
            assertTrue(app.whatsAppRows(video = true).none { it.name == "Zorba Test" })
        } finally { resolver.delete(person, null, null) }
    }

    /** Only the first half. The workflow then restarts the phone and waits for the ringing. */
    @Test fun a_timer_waits_for_the_restart() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("restart") == "yes")
        assertTrue(say("Set a timer for 4 minutes").contains("4 minutes"))
    }

    /** Only the first half. The workflow then kills Ultron and waits until it listens again by itself. */
    @Test fun the_wake_word_is_switched_on() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("restart") == "yes")
        app.startActivity(Intent(app, UltronActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        while (activity() == null) Thread.sleep(200)
        val settings = main { activity()!!.settings }
        runBlocking { settings.update { it.copy(wakeOn = true) } }
    }

    private fun activity(): UltronActivity? = main { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? UltronActivity }

    /** Opens each screen in both languages and saves a picture of it. */
    @Test fun every_screen_opens() {
        fun wait(what: String, done: () -> Boolean) {
            val end = System.currentTimeMillis() + 120_000
            while (!done()) { check(System.currentTimeMillis() < end) { what }; Thread.sleep(100) }
            android.waitForIdle { }
            Thread.sleep(400)
        }
        val folder = File(app.getExternalFilesDir(null), "screens").apply { deleteRecursively(); mkdirs() }
        app.startActivity(Intent(app, UltronActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        wait("start") { activity() != null }
        main { activity()?.setup?.finish() }
        for (language in listOf(AppLanguage.HEBREW, AppLanguage.ENGLISH)) {
            main { language.apply() }
            wait("$language") { activity()?.resources?.configuration?.locales?.get(0)?.language?.let { if (it == "iw") "he" else it } == if (language == AppLanguage.HEBREW) "he" else "en" }
            for (screen in ALL_SCREENS) {
                val navigator = main { activity()!!.navigator }
                navigator.open(screen)
                wait(screen) { navigator.wanted.value == null && activity() != null }
                Log.i(TAG, "$language $screen")
                android.uiAutomation.takeScreenshot()?.let { picture -> File(folder, "${language.name.lowercase()}-${screen.replace('/', '-')}.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) } }
            }
        }
    }

    private companion object { const val TAG = "UltronTest" }
}
