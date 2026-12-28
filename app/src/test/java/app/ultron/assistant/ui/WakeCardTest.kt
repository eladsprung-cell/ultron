package app.ultron.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.chat.Question
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.control.TaskState
import app.ultron.assistant.ui.control.NumberLabels
import app.ultron.assistant.ui.control.TaskBar
import app.ultron.assistant.core.messages.NoteAnswer
import app.ultron.assistant.core.messages.NoteState
import app.ultron.assistant.core.messages.NoteStep
import app.ultron.assistant.ui.messages.NotePanel
import androidx.compose.runtime.Composable
import app.ultron.assistant.ui.theme.UltronTheme
import androidx.compose.ui.semantics.getOrNull
import app.ultron.assistant.ui.wake.WakeContent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The small window that opens after the wake word. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], application = android.app.Application::class)
class WakeCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var answered: Int? = -1

    private fun show(state: ChatState, name: String) = show(name) { WakeContent(state, false, { answered = it }) {} }

    private fun show(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltronTheme(content = content) }
        compose.mainClock.advanceTimeBy(1_000)
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screens/$name.png").apply { parentFile?.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `a question can be answered by touch`() {
        show(ChatState(question = Question(LocalizedText("להתקשר לאמא?", "Call Mom?"))), "he-wake-question")
        compose.onNodeWithText("להתקשר לאמא?").assertIsDisplayed()
        compose.onNodeWithText("כן").performClick()
        assertEquals(0, answered)
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `a meeting is answered on the screen, and says why`() {
        show(ChatState(reply = "השעה 12:10.", situation = app.ultron.assistant.core.situation.Situation.MEETING), "he-wake-meeting")
        compose.onNodeWithText("פגישה: עונה רק על המסך").assertIsDisplayed()
    }

    private fun missing(prefix: String, button: String) {
        val languages = listOf(app.ultron.assistant.core.speech.Language.HEBREW, app.ultron.assistant.core.speech.Language.ENGLISH)
        var fetched: app.ultron.assistant.core.speech.Language? = null
        show("$prefix-wake-missing") { WakeContent(ChatState(speechError = app.ultron.assistant.core.speech.SpeechError.OFFLINE, missingHearing = languages.take(1), comingHearing = languages.drop(1)), false, {}, fetch = { fetched = it }) {} }
        compose.onNodeWithText(button).performClick()
        assertEquals(languages.first(), fetched)
    }
    @Test @Config(qualifiers = "en-w360dp-h640dp-xhdpi") fun `the missing file is offered in English`() = missing("en", "Download Hebrew hearing: \u206644\u00A0MB\u2069")
    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `the missing file is offered in Hebrew`() = missing("he", "להוריד הבנת עברית: \u206644\u00A0MB\u2069")

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `a voice message waits for an answer`() {
        var said: NoteAnswer? = null
        show("he-note") { NotePanel(NoteState(NoteStep.DECIDE, person = "אמא", words = "אני בדרך"), { said = it }) {} }
        compose.onNodeWithText("ביטול").performClick()
        assertEquals(NoteAnswer.CANCEL, said)
        compose.onNodeWithText("שליחה").performClick()
        assertEquals(NoteAnswer.SEND, said)
    }

    @Test @Config(qualifiers = "iw-w360dp-h1400dp-xhdpi") fun `the steps of a task are in plain words`() {
        var saved: app.ultron.assistant.core.teach.TaughtTask? = null
        val steps = listOf(
            app.ultron.assistant.core.teach.TaughtStep(app.ultron.assistant.core.teach.StepKind.OPEN, "com.whatsapp"),
            app.ultron.assistant.core.teach.TaughtStep(app.ultron.assistant.core.teach.StepKind.TAP, "com.whatsapp", "דני", "row"),
        )
        show("he-taught-steps") { androidx.compose.foundation.layout.Column { app.ultron.assistant.ui.teach.StepEditor(app.ultron.assistant.core.teach.TaughtTask(3, "שלח מיקום", app.ultron.assistant.core.teach.Taught.write(steps), approved = false), { "WhatsApp" }, { saved = it }, {}, {}) } }
        compose.onNodeWithText("2. לגעת ב\"דני\"").assertIsDisplayed()
        compose.onNodeWithText("קראתי את הצעדים ואישרתי").performClick()
        assertEquals(true, saved?.approved)
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `an offer waits for a tap`() {
        var tapped = ""
        val offer = app.ultron.assistant.core.helper.Offer(app.ultron.assistant.core.helper.OfferKind.CALL, "03-522 1234", "com.whatsapp")
        show("he-offer") { app.ultron.assistant.ui.helper.Bubble(offer, { tapped += "yes" }, { tapped += "save" }, { tapped += "never" }, {}) }
        assertEquals("", tapped)
        compose.onNodeWithText("לשמור את המספר").performClick()
        compose.onNodeWithText("לא להציע את זה כאן שוב").performClick()
        assertEquals("savenever", tapped)
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `replies say that they are not sent`() {
        var put = ""
        show("he-replies") { app.ultron.assistant.ui.helper.ResultPanel(app.ultron.assistant.core.helper.HelperPanel(app.ultron.assistant.core.helper.OfferKind.REPLY, replies = listOf("כן, אני מגיע", "לא היום", "אולי מחר?")), { put = it }) {} }
        compose.onNodeWithText("נגיעה מכניסה את הטקסט לתיבה. הוא לא נשלח.").assertIsDisplayed()
        compose.onNodeWithText("לא היום").performClick()
        assertEquals("לא היום", put)
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `what was saved can be undone from the card`() {
        var undone = false
        show("he-saved-card") { app.ultron.assistant.ui.saved.SavedCard(app.ultron.assistant.core.saved.SavedItem(title = "קפה נועה", address = "רחוב דיזנגוף 99, תל אביב", phone = "03-522 1234", link = "https://instagram.com/cafenoa", savedAt = 1), {}, {}, { undone = true }) }
        compose.onNodeWithText("ביטול").performClick()
        assertEquals(true, undone)
    }

    private val planned = TaskState(plan = listOf("לפתוח את הגלריה", "לפתוח את התפריט", "לבחור מיון לפי תאריך"), at = 1, running = true, steps = 4)
    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `a task shows its plan and offers to keep it`() {
        show("he-task-plan") { TaskBar(planned, 3, {}, {}, {}, {}) }
        compose.onNodeWithText("לפתוח את התפריט", substring = true).assertExists()
    }
    @Test @Config(qualifiers = "en-w360dp-h640dp-xhdpi") fun `a finished task can become an ability`() {
        var saved = false
        show("en-task-offer") { TaskBar(TaskState(plan = listOf("Open the gallery", "Choose the order"), at = 2, result = LocalizedText("x", "Your gallery now starts with the oldest."), worked = true), 3, {}, {}, {}, {}, offer = "sort my gallery") { saved = true } }
        compose.onNodeWithText("Save").performClick()
        assertTrue(saved)
    }
    @Test @Config(qualifiers = "iw-w360dp-h900dp-xhdpi") fun `an ability shows its steps`() {
        val steps = app.ultron.assistant.core.general.PlannedSteps.write(listOf("תפעיל נא לא להפריע", "תפעיל טיימר ל-50 דקות").map { app.ultron.assistant.core.general.PlannedStep("x", said = it) })
        show("he-ability") { app.ultron.assistant.ui.general.AbilityPanel(app.ultron.assistant.core.general.Ability(name = "מצב לימודים", steps = steps), { LocalizedText(it.said, it.said) }, {}, {}, {}) }
        compose.onNodeWithText("2. תפעיל טיימר ל-50 דקות").assertExists()
    }

    @Test @Config(qualifiers = "iw-w360dp-h640dp-xhdpi") fun `a task asks before it sends`() {
        var yes: Boolean? = null
        show("he-task") {
            androidx.compose.foundation.layout.Box {
                NumberLabels(ScreenView("a", "A", List(6) { ScreenItem(it + 1, "x", clickable = true, left = 100 * it, top = 500 + 100 * it) }))
                TaskBar(TaskState(running = true, steps = 3, question = LocalizedText("לגעת ב\"שליחה\" ב-WhatsApp?", "?")), 12, {}, {}, { yes = it }, {})
            }
        }
        compose.onNodeWithText("לא").performClick()
        assertEquals(false, yes)
    }

    @Test @Config(qualifiers = "en-w360dp-h640dp-xhdpi") fun `it shows what was heard`() {
        show(ChatState(listening = true, heard = "timer for one minute"), "en-wake-heard")
        compose.onNodeWithText("timer for one minute").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w360dp-h640dp-xhdpi") fun `a tap on the circle stops him while he talks`() {
        var stopped = 0
        show("en-wake-speaking") { WakeContent(ChatState(reply = "The sky is blue because"), true, {}, { stopped++ }) {} }
        compose.onNode(androidx.compose.ui.test.SemanticsMatcher("stop") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Stop" }).performClick()
        assertEquals(1, stopped)
    }
}
