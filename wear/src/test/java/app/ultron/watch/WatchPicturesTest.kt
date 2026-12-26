package app.ultron.watch

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.wear.watchface.complications.data.ComplicationType
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of every state on a small round watch, in both languages. They are saved to wear/build/screens. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WatchPicturesTest(private val language: String) {
    @get:Rule(order = 0) val size = object : org.junit.rules.ExternalResource() { override fun before() = org.robolectric.RuntimeEnvironment.setQualifiers("$language-w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav") }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()
    private val pressed = mutableListOf<String>()

    private fun picture(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        compose.runOnIdle {
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            File("build/screens/$language-$name.png").apply { parentFile?.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun every_state() {
        val hebrew = language == "iw"
        fun t(he: String, en: String) = if (hebrew) he else en
        val screen = mutableStateOf<Screen>(Screen.Idle)
        val voice = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { WatchTheme { WatchScreen(screen.value, false, voice.value, Buttons({ pressed += "talk" }, { pressed += "type" }, { pressed += "language" }, { pressed += "answer $it" }, { pressed += "stop" })) } }
        fun show(name: String, now: Screen) { compose.runOnUiThread { screen.value = now; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; repeat(3) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }; picture(name) }
        fun from(phase: Phase, text: String = "", options: List<String> = emptyList(), hidden: Boolean = false, locked: Boolean = false) = Screen.From(ToWatch(1, phase, text, hebrew, 3, options, hidden, phoneLocked = locked))
        fun text(id: Int) = compose.activity.getString(id)

        show("idle", Screen.Idle)
        compose.onNodeWithContentDescription(text(R.string.speak_now)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(text(R.string.type)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(text(R.string.other_language_label)).assertIsDisplayed().performClick()
        assertEquals(listOf("talk", "type", "language"), pressed)
        show("finding", Screen.Finding)
        show("thinking", from(Phase.THINKING, locked = true))
        show("yes-no", from(Phase.ASKING, t("להתקשר לאמא?", "Call Mom?")))
        compose.onNodeWithText(text(R.string.yes)).performClick()
        assertEquals("answer 0", pressed.last())
        show("options", from(Phase.ASKING, t("למי להתקשר?", "Who should I call?"), listOf(t("דני כהן", "Dani Cohen"), t("דני לוי", "Dani Levi"))))
        show("on-phone", from(Phase.ASKING, hidden = true))
        show("private", from(Phase.DONE, hidden = true))
        show("done", from(Phase.DONE, t("הטיימר פועל: 10 דקות. הוא יצלצל ב-14:30.", "The timer is on: 10 minutes. It rings at 14:30.")))
        voice.value = true
        show("no-voice", from(Phase.DONE, t("מחר יהיה שמשי, 24 מעלות.", "Tomorrow is sunny, 24 degrees.")))
        show("off", from(Phase.OFF)); show("kids", from(Phase.KIDS)); show("no-phone", Screen.NoPhone); show("no-speech", Screen.NoSpeech); show("too-late", Screen.TooLate)
    }

    @Test fun the_watch_face_gets_the_core() {
        val face = Robolectric.buildService(CoreComplication::class.java).create().get()
        for (type in listOf(ComplicationType.SMALL_IMAGE, ComplicationType.MONOCHROMATIC_IMAGE, ComplicationType.SHORT_TEXT)) assertNotNull(face.getPreviewData(type))
        assertEquals(null, face.getPreviewData(ComplicationType.RANGED_VALUE))
    }

    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun languages() = listOf("iw", "en") }
}
