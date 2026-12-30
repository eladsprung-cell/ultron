package app.ultron.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.os.LocaleListCompat
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeDecider
import app.ultron.assistant.FakeContacts
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeField
import app.ultron.assistant.FakeAlerts
import app.ultron.assistant.FakeMessageSender
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.FakeSmsBox
import app.ultron.assistant.NoRecorder
import app.ultron.assistant.NoScreen
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.FakeSender
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.dictation.Sender
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.RecorderScreen
import app.ultron.assistant.core.messages.SmsBox
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.schedule.AlarmClock
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.VoiceInterrupt
import app.ultron.assistant.core.update.AppVersion
import app.ultron.assistant.core.update.Release
import app.ultron.assistant.core.update.ReleaseSource
import app.ultron.assistant.di.ServicesModule
import app.ultron.assistant.ui.core.CoreState
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.io.File
import java.time.DayOfWeek
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Runs the real app screens in both languages and saves pictures to app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], qualifiers = "w360dp-h780dp-xhdpi")
@HiltAndroidTest
@UninstallModules(ServicesModule::class)
class AppScreensTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<UltronActivity>()

    @BindValue val source: ReleaseSource = object : ReleaseSource {
        override suspend fun latest() = Release(AppVersion(99, 0, 0), "https://github.com/x", 12_000_000, "ab")
        override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) = Unit
    }

    private fun message(text: String, minute: Int, incoming: Boolean) =
        ChatMessage(minute.toLong(), ChatApp.SMS, "אמא", if (incoming) "אמא" else "", text, 1_800_000_000_000 + minute * 60_000, incoming, true)

    private val fakeBrain = FakeBrain()
    @BindValue val brain: Brain = fakeBrain
    @BindValue val decider: app.ultron.assistant.core.brain.Decider = FakeDecider()
    @BindValue val secrets: SecretBox = FakeSecretBox()
    @BindValue val ears: SpeechToText = FakeEars()
    @BindValue val speaker: Speaker = FakeSpeaker()
    @BindValue val contacts: Contacts = FakeContacts()
    @BindValue val clock: AlarmClock = FakeAlarmClock()
    @BindValue val fields: TextFields = FakeField()
    @BindValue val sender: Sender = FakeSender()
    @BindValue val alerts: Alerts = FakeAlerts()
    @Inject lateinit var quiet: app.ultron.assistant.core.messages.SmartQuiet
    @Inject lateinit var replies: app.ultron.assistant.core.messages.Replies
    @Inject lateinit var chatMessages: app.ultron.assistant.core.messages.ChatMessageDao
    @BindValue val smsBox: SmsBox = FakeSmsBox(
        mapOf("אמא" to listOf(message("מתי מגיעים?", 1, true), message("עוד עשר דקות", 2, false), message("Great, see you soon", 3, true))),
    )
    @BindValue val messageSender: MessageSender = FakeMessageSender()
    @BindValue val screen: Screen = NoScreen()
    @BindValue val links: LinkOpener = LinkOpener { _, _ -> false }
    @BindValue val web: app.ultron.assistant.core.info.Web = app.ultron.assistant.FakeWeb()
    @BindValue @JvmField val hearing: app.ultron.assistant.core.offline.HearingEngine = app.ultron.assistant.FakeHearing()
    @BindValue @JvmField val microphone: app.ultron.assistant.core.offline.Microphone = object : app.ultron.assistant.core.offline.Microphone { override fun sound() = kotlinx.coroutines.flow.emptyFlow<ShortArray>() }
    @BindValue val phoneHearing: app.ultron.assistant.core.offline.PhoneHearing = app.ultron.assistant.FakePhoneHearing(
        app.ultron.assistant.core.offline.PhoneLanguages(emptyMap(), mapOf(app.ultron.assistant.core.speech.Language.ENGLISH to app.ultron.assistant.core.offline.OfflineEar.USUAL)))
    @BindValue @JvmField val phoneModel: app.ultron.assistant.core.offline.PhoneModel = app.ultron.assistant.FakePhoneModel()
    @BindValue @JvmField val routineHardware: app.ultron.assistant.core.routine.RoutineHardware = app.ultron.assistant.FakeRoutineHardware()
    @BindValue @JvmField val alertBox: app.ultron.assistant.core.routine.AlertBox = app.ultron.assistant.FakeAlertBox()
    @BindValue @JvmField val ownerCheck: app.ultron.assistant.core.profile.OwnerCheck = app.ultron.assistant.FakeOwnerCheck()
    @BindValue @JvmField val voicePrints: app.ultron.assistant.core.profile.VoicePrints = app.ultron.assistant.FakeVoicePrints(ready = false)
    @BindValue @JvmField val earbuds: app.ultron.assistant.core.phone.Earbuds = app.ultron.assistant.FakeEarbuds()
    @BindValue @JvmField val homeNet: app.ultron.assistant.core.hub.HomeNet = app.ultron.assistant.FakeHomeNet()
    @BindValue val placeFinder: app.ultron.assistant.core.info.PlaceFinder = app.ultron.assistant.core.info.PlaceFinder { null }
    @BindValue val calendar: app.ultron.assistant.core.calendar.CalendarBox = app.ultron.assistant.FakeCalendar()
    @BindValue val players: app.ultron.assistant.core.music.Players = app.ultron.assistant.FakePlayers()
    @BindValue val camera: app.ultron.assistant.core.phone.CameraScreen = app.ultron.assistant.FakeCamera()
    @BindValue val fileFinder: app.ultron.assistant.core.files.FileFinder = app.ultron.assistant.FakeFiles()
    @BindValue val fileSender: app.ultron.assistant.core.files.FileSender = app.ultron.assistant.FakeFileSender()
    @BindValue val surroundings: app.ultron.assistant.core.helper.Surroundings = app.ultron.assistant.FakeSurroundings()
    @BindValue val smallModel: app.ultron.assistant.core.helper.SmallModel = app.ultron.assistant.core.helper.SmallModel { null }
    @BindValue val pictureReader: app.ultron.assistant.core.look.PictureReader = app.ultron.assistant.FakePictureReader("Open daily 9-17\nPlease ring the bell")
    @BindValue val metronome: app.ultron.assistant.core.phone.Metronome = app.ultron.assistant.FakeMetronome()
    @BindValue val phoneSenses: app.ultron.assistant.core.sense.PhoneSenses = app.ultron.assistant.FakeSenses(app.ultron.assistant.core.sense.PhoneSenses.Sense.LIGHT to floatArrayOf(120f))
    @BindValue val transitHardware: app.ultron.assistant.core.transit.TransitHardware = app.ultron.assistant.FakeTransitHardware()
    @BindValue val friendNet: app.ultron.assistant.core.friends.FriendNet = app.ultron.assistant.FakeFriendNet()
    @BindValue val watchNet: app.ultron.assistant.core.watch.WatchNet = app.ultron.assistant.FakeWatchNet()
    @BindValue val watchQuestion: app.ultron.assistant.core.watch.PhoneScreen = app.ultron.assistant.core.watch.PhoneScreen { }
    @BindValue val tones: app.ultron.assistant.core.phone.Tones = app.ultron.assistant.FakeTones()
    @BindValue val callHistory: app.ultron.assistant.core.calls.CallHistory = app.ultron.assistant.FakeCallHistory()
    @BindValue val callPhone: app.ultron.assistant.core.calls.CallPhone = app.ultron.assistant.FakeCallPhone()
    @BindValue val friendHardware: app.ultron.assistant.core.friends.FriendHardware = app.ultron.assistant.FakeFriendHardware()
    @BindValue val addressFinder: app.ultron.assistant.core.transit.AddressFinder = app.ultron.assistant.core.transit.AddressFinder { null }
    @BindValue val liveBuses: app.ultron.assistant.core.transit.LiveBuses = app.ultron.assistant.core.transit.LiveBuses { null }
    @BindValue val translator: app.ultron.assistant.core.translate.Translator = app.ultron.assistant.FakeTranslator()
    @BindValue val recorder: RecorderScreen = NoRecorder()
    @Inject lateinit var quick: app.ultron.assistant.ui.quick.QuickSurfaces
    @Inject lateinit var scheduler: Scheduler
    @Inject lateinit var lists: Lists
    @Inject lateinit var places: app.ultron.assistant.core.routine.PlaceBook
    @Inject lateinit var routines: app.ultron.assistant.core.routine.Routines
    @Inject lateinit var deeds: app.ultron.assistant.core.mind.DeedDao
    @Inject lateinit var registry: ActionRegistry
    @Inject lateinit var commands: CommandEngine
    @BindValue val interrupt: VoiceInterrupt = object : VoiceInterrupt { override suspend fun awaitVoice() = false }
    @BindValue val closer: app.ultron.assistant.core.control.AppCloser = app.ultron.assistant.FakeCloser()

    @Inject lateinit var setup: app.ultron.assistant.core.settings.Setup
    @Inject lateinit var deviceState: app.ultron.assistant.core.action.DeviceState
    private val cut = mutableListOf<String>()

    @Inject lateinit var wake: app.ultron.assistant.core.wake.Wake

    @Test fun `the chat shows how to remove the permanent notification`() {
        listOf(AppLanguage.HEBREW to "he", AppLanguage.ENGLISH to "en").forEach { (language, prefix) ->
            switchTo(language)
            wake.shown.value = true
            compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText(text(R.string.wake_advice_title)).fetchSemanticsNodes().isNotEmpty() }
            compose.mainClock.advanceTimeBy(500)
            picture("$prefix-notification-advice")
            wake.shown.value = false
            compose.mainClock.advanceTimeBy(500)
        }
        wake.shown.value = true
        wake.closeAdvice()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0, compose.onAllNodesWithText(text(R.string.wake_advice_title)).fetchSemanticsNodes().size)
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun `a notification that was swiped away does not come back`() {
        shadowOf(compose.activity.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val manager = compose.activity.getSystemService(android.app.NotificationManager::class.java)
        val service = org.robolectric.Robolectric.buildService(app.ultron.assistant.core.wake.WakeService::class.java, android.content.Intent()).create().startCommand(0, 1)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val shown = shadowOf(service.get()).lastForegroundNotification
        assertEquals(text(R.string.wake_note_remove), shown.actions.last().title.toString())
        manager.cancelAll()
        service.get().onStartCommand(shadowOf(shown.deleteIntent).savedIntent, 0, 2)
        wake.status.value = wake.status.value.copy(paused = app.ultron.assistant.core.wake.PauseReason.CALL)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, manager.activeNotifications.size)
        // The same change without the swipe shows the pause.
        wake.dismissed = false
        wake.status.value = wake.status.value.copy(paused = app.ultron.assistant.core.wake.PauseReason.BATTERY)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, manager.activeNotifications.size)
        service.destroy()
    }

    @Before fun start() { hilt.inject(); setup.finish() }

    /** Text that does not fit its place, on the screen that is shown now. */
    private fun lookForCutText(name: String) {
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val found = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.runOnUiThread { node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(found) }
            found.filter { text ->
                text.multiParagraph.didExceedMaxLines || (0 until text.lineCount).any { text.isLineEllipsized(it) || text.getLineRight(it) - text.getLineLeft(it) > text.size.width + 2 } || text.multiParagraph.height > text.size.height + 2
            }.forEach { cut += "$name: ${it.layoutInput.text.text.take(60)}" }
        }
    }

    @After fun resetLanguage() = AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())

    private fun text(@StringRes id: Int, vararg arguments: Any) = compose.activity.getString(id, *arguments)

    private fun tap(@StringRes id: Int) {
        val node = compose.onNode(hasText(text(id)) and hasClickAction())
        runCatching { node.performScrollTo() } // The bottom bar does not scroll.
        compose.mainClock.advanceTimeBy(500)
        node.performClick()
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun picture(name: String) {
        lookForCutText(name)
        val view: View = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun switchTo(language: AppLanguage) {
        compose.mainClock.autoAdvance = false // The core animation never ends.
        compose.runOnUiThread { language.apply() }
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.activity.resources.configuration.locales[0].language in language.codes()
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun AppLanguage.codes() = if (this == AppLanguage.HEBREW) setOf("he", "iw") else setOf("en")

    private fun chat(prefix: String) {
        val (question, answer) = if (prefix == "he") {
            "למה YouTube בחינם?" to "כי הוא מתפרנס מפרסומות. אפשר לשלם כדי לצפות בלי."
        } else {
            "Why is YouTube free?" to "It earns money from ads. You can pay to watch without them."
        }
        fakeBrain.script = { emit(BrainEvent.Text(answer)) }
        compose.onNode(hasSetTextAction()).performTextInput(question)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription(text(R.string.chat_send)).performClick()
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithContentDescription(text(R.string.chat_retry)).fetchSemanticsNodes().isNotEmpty()
        }
        see(answer)
        picture("$prefix-chat-answer")
        fakeBrain.script = { throw app.ultron.assistant.core.brain.BrainException(app.ultron.assistant.core.brain.BrainError.LIMIT) }
        compose.onNodeWithContentDescription(text(R.string.chat_retry)).performClick()
        compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText(text(R.string.chat_search_instead)).fetchSemanticsNodes().isNotEmpty() }
        picture("$prefix-chat-limit")
        compose.onNodeWithContentDescription(text(R.string.chat_history)).performClick()
        compose.mainClock.advanceTimeBy(1_000) // The chat, with the same text, is gone after this.
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText(question).fetchSemanticsNodes().isNotEmpty()
        }
        picture("$prefix-history")
        compose.onNodeWithContentDescription(text(R.string.back)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun listsTab(prefix: String) {
        val hebrew = prefix == "he"
        val tomorrow = scheduler.localNow().plusDays(1).withHour(7).withMinute(30).withSecond(0).withNano(0)
        runBlocking {
            scheduler.startTimer(600, if (hebrew) "פסטה" else "Pasta")
            scheduler.plan(Kind.ALARM, tomorrow, setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY))
            scheduler.plan(Kind.ALARM, tomorrow.withHour(9))
            scheduler.plan(Kind.REMINDER, tomorrow, label = if (hebrew) "להתקשר לסבתא" else "Call Grandma")
            lists.add(Lists.SHOPPING, if (hebrew) "חלב, ביצים ולחם" else "milk, eggs and bread")
        }
        tap(R.string.tab_lists)
        listOf(
            Triple(R.string.lists_timers, if (hebrew) "פסטה" else "Pasta", "timers"),
            Triple(R.string.lists_alarms, "9:30", "alarms"),
            Triple(R.string.lists_reminders, if (hebrew) "להתקשר לסבתא" else "Call Grandma", "reminders"),
            Triple(R.string.lists_stopwatch, "0:00", "stopwatch"),
            Triple(R.string.lists_shopping, if (hebrew) "ביצים" else "eggs", "shopping"),
        ).forEach { (chip, expected, name) ->
            tap(chip)
            compose.waitUntil(5_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
            }
            picture("$prefix-lists-$name")
        }
        listOf(
            Triple(R.string.lists_timers, R.string.timer_new, "timer"), Triple(R.string.lists_alarms, R.string.alarm_new, "alarm"),
            Triple(R.string.lists_reminders, R.string.reminder_new, "reminder"),
        ).forEach { (chip, button, name) ->
            tap(chip)
            tap(button)
            dialogPicture("$prefix-new-$name")
            tap(R.string.cancel)
        }
        // A command opens the full list of what Ultron can do.
        tap(R.string.tab_chat)
        compose.onNode(hasSetTextAction()).performTextInput(if (hebrew) "מה אתה יודע לעשות" else "what can you do")
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription(text(R.string.chat_send)).performClick()
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText(text(R.string.capabilities_count, registry.definitions.size - 1)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(1_000)
        picture("$prefix-capabilities")
        compose.onNodeWithContentDescription(text(R.string.back)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun dialogPicture(name: String) {
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
            view.width > 0 && view.height > 0
        }
        compose.mainClock.advanceTimeBy(500)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screens/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(words: String, part: Boolean = false) {
        compose.waitUntil(8_000) {
            compose.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(words, substring = part).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(500)
    }

    /** Large text pushes things down the page, so this may have to scroll. */
    private fun mindTab(prefix: String) {
        val hebrew = prefix.startsWith("he")
        runBlocking {
            places.save(app.ultron.assistant.core.info.Place(if (hebrew) "בית" else "Home", 32.0, 34.0))
            routines.save(app.ultron.assistant.core.routine.Routine(name = if (hebrew) "ערב" else "Evening", trigger = app.ultron.assistant.core.routine.Trigger(app.ultron.assistant.core.routine.TriggerKind.ARRIVE, name = if (hebrew) "בית" else "Home").toJson(), steps = "open Spotify"))
            val names = if (hebrew) listOf("contact=אמא", "contact=דני", "app=Spotify", "app=ויז") else listOf("contact=Mom", "contact=Danny", "app=Spotify", "app=Waze")
            names.forEachIndexed { i, about -> repeat(3 - i / 2) { deeds.add(app.ultron.assistant.core.mind.Deed(at = System.currentTimeMillis() - i * 40_000_000L, action = "open_app", hebrew = "פתיחת אפליקציה", english = "Opens an app", details = about.substringAfter('='), ok = i != 3, resultHebrew = if (i == 3) "אין אינטרנט." else "בוצע.", resultEnglish = if (i == 3) "There is no internet." else "Done.", asked = i == 1, byItself = i == 2, about = about)) } }
        }
        tap(R.string.tab_mind)
        for ((chip, name) in listOf(R.string.mind_now to "now", R.string.mind_knows to "knows", R.string.mind_map to "map", R.string.mind_history to "history")) {
            tap(chip)
            repeat(30) { compose.mainClock.advanceTimeByFrame(); Thread.sleep(10) }
            picture("$prefix-mind-$name")
        }
    }

    private fun see(words: String) {
        // A list from the database can come a moment after its page.
        runCatching { waitFor(words) }
        val node = compose.onNodeWithText(words)
        if (runCatching { node.assertIsDisplayed() }.isFailure) {
            compose.mainClock.autoAdvance = true
            try { node.performScrollTo() } finally { compose.mainClock.autoAdvance = false }
            node.assertIsDisplayed()
        }
    }

    private fun press(words: String) {
        val node = compose.onNodeWithText(words)
        compose.mainClock.autoAdvance = true
        try { node.performScrollTo() } finally { compose.mainClock.autoAdvance = false }
        node.performClick()
        compose.mainClock.advanceTimeByFrame()
    }

    /** The smart hub, with the demo devices. */
    private fun hubTab(prefix: String) {
        val hebrew = prefix.startsWith("he")
        fun back() { compose.onNodeWithContentDescription(text(R.string.back)).performClick(); compose.mainClock.advanceTimeBy(1_000) }
        tap(R.string.tab_smart_hub)
        waitFor(text(R.string.hub_add))
        press(text(R.string.hub_add))
        waitFor(text(R.string.hub_search))
        picture("$prefix-hub-connect")
        press(text(R.string.hub_demo))
        compose.mainClock.advanceTimeBy(1_000)
        picture("$prefix-hub-connect-end")
        back()
        waitFor(text(R.string.hub_demo_banner))
        val lamp = if (hebrew) "אור ראשי" else "Main light"
        waitFor(lamp)
        picture("$prefix-hub")
        press(lamp)
        waitFor(text(R.string.hub_nickname_note))
        picture("$prefix-hub-device")
        back()
        waitFor(text(R.string.hub_scenes))
        press(text(R.string.hub_scenes))
        waitFor(text(R.string.hub_scene_movie))
        press(text(R.string.hub_scene_movie))
        waitFor(text(R.string.hub_scene_name))
        picture("$prefix-hub-scene")
        // Back from the editor, then from the list of scenes.
        back()
        back()
        waitFor(text(R.string.hub_add))
        press(text(R.string.hub_add))
        waitFor(text(R.string.hub_search))
        press(text(R.string.hub_demo))
        compose.mainClock.advanceTimeBy(1_000)
        back()
    }

    private fun visitEverything(prefix: String) {
        hubTab(prefix)
        tap(R.string.tab_chat)
        see(text(R.string.chat_hello))
        picture("$prefix-chat")
        chat(prefix)
        listsTab(prefix)
        mindTab(prefix)
        tap(R.string.tab_messages)
        compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText("אמא").fetchSemanticsNodes().isNotEmpty() }
        picture("$prefix-messages")
        compose.onNodeWithText("אמא").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText("עוד עשר דקות").fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(500)
        picture("$prefix-messages-chat")
        tap(R.string.tab_chat)

        tap(R.string.tab_settings)
        see(text(R.string.language))
        picture("$prefix-settings")

        listOf(
            Triple(R.string.phone_test, R.string.phone_test_how, "phone-test"),
            Triple(R.string.settings_brain, R.string.key_open_studio, "brain"),
            Triple(R.string.settings_offline, R.string.offline_works_title, "offline"),
            Triple(R.string.taught_title, R.string.taught_what, "taught"),
            Triple(R.string.abilities_title, R.string.abilities_what, "abilities"),
            Triple(R.string.phrases_title, R.string.phrases_what, "phrases"),
            Triple(R.string.driving_title, R.string.driving_never, "drive-settings"),
            Triple(R.string.caller_title, R.string.caller_what, "caller"),
            Triple(R.string.side_title, R.string.side_steps, "side-key"),
            Triple(R.string.unable_title, R.string.unable_what, "unable"),
            Triple(R.string.transit_title, R.string.transit_what, "transit"),
            Triple(R.string.friends_title, R.string.friends_what, "friends"),
            Triple(R.string.games_title, R.string.games_what, "games"),
            Triple(R.string.helper_title, R.string.helper_what, "helper"),
            Triple(R.string.extras, R.string.extras_name_note, "extras"),
            Triple(R.string.routines, R.string.routines_how, "routines"),
            Triple(R.string.proactive, R.string.proactive_how, "proactive"),
            Triple(R.string.profiles, R.string.profiles_how, "profiles"),
            Triple(R.string.backup, R.string.backup_what, "backup"),
            Triple(R.string.feedback, R.string.feedback_how, "feedback"),
            Triple(R.string.personality, R.string.personality_note, "personality"),
            Triple(R.string.settings_voice, R.string.voice_listen_title, "voice"),
            Triple(R.string.settings_wake, R.string.wake_phrases, "wake"),
            Triple(R.string.dictation, R.string.dictation_words_title, "dictation"),
            Triple(R.string.settings_lock, R.string.lock_how, "lock"),
            Triple(R.string.settings_info, R.string.info_city_note, "info"),
            Triple(R.string.translate_title, R.string.translate_english, "translate"),
            Triple(R.string.settings_control, R.string.control_how, "control"),
            Triple(R.string.settings_alerts, R.string.alerts_apps, "alerts"),
            Triple(R.string.settings_memory, R.string.memory_intro, "memory"),
            Triple(R.string.settings_privacy, R.string.privacy_phone_title, "privacy"),
            Triple(R.string.permissions, R.string.permissions_intro, "permissions"),
            Triple(R.string.settings_guide, R.string.guide_intro, "guide"),
            Triple(R.string.settings_updates, R.string.update_download, "updates"),
            Triple(R.string.settings_core, R.string.core_preview_note, "core"),
        ).forEach { (link, expected, name) ->
            tap(link)
            see(text(expected))
            if (link == R.string.feedback) waitFor("Recent errors:", part = true)
            picture("$prefix-$name")
            if (link == R.string.games_title) {
                tap(R.string.game_tic)
                waitFor(text(R.string.game_give_up))
                // The opening sentence is longer than "one moment" and pushes the board down, so it has to be there before the tap.
                waitFor("1, 2, 3", part = true)
                val five = compose.onNode(hasText("5") and hasClickAction())
                compose.mainClock.autoAdvance = true
                try { five.performScrollTo() } finally { compose.mainClock.autoAdvance = false }
                compose.mainClock.advanceTimeBy(500)
                five.performClick()
                waitFor("✕")
                picture("$prefix-tic")
                tap(R.string.game_end)
                waitFor(text(R.string.games_what))
            }
            if (link == R.string.phone_test) {
                tap(R.string.accuracy_open)
                see(text(R.string.accuracy_everyday_how))
                picture("$prefix-hearing-test")
                compose.onNodeWithContentDescription(text(R.string.back)).performClick()
                compose.mainClock.advanceTimeBy(1_000)
                see(text(expected))
            }
            if (link == R.string.personality) {
                // The other two, and back to the first for the rest of the pictures.
                app.ultron.assistant.core.persona.Personality.entries.reversed().forEach { who ->
                    val node = compose.onNode(hasText(if (prefix.startsWith("he")) who.title.hebrew else who.title.english) and hasClickAction())
                    node.performScrollTo()
                    node.performClick()
                    compose.waitUntil(5_000) {
                        compose.mainClock.advanceTimeByFrame()
                        runCatching { node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Selected] }.getOrDefault(false)
                    }
                    compose.mainClock.advanceTimeBy(1_500)
                    picture("$prefix-personality-${who.name.lowercase()}")
                }
            }
            if (link == R.string.extras) for ((words, part) in listOf(R.string.files_folders to "files", R.string.sounds_title to "sounds")) { see(text(words)); picture("$prefix-extras-$part") }
            if (link == R.string.settings_core) {
                CoreState.entries.forEach { tap(it.label); picture("$prefix-core-${it.name.lowercase()}") }
            }
            compose.onNodeWithContentDescription(text(R.string.back)).performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test fun `every screen works in English, left to right`() {
        switchTo(AppLanguage.ENGLISH)
        assertEquals(View.LAYOUT_DIRECTION_LTR, compose.activity.resources.configuration.layoutDirection)
        assertEquals("Settings", text(R.string.tab_settings))
        visitEverything("en")
        assertEquals("", cut.joinToString("\n"))
    }

    @Test fun `every screen works in Hebrew, right to left`() {
        switchTo(AppLanguage.HEBREW)
        assertEquals(View.LAYOUT_DIRECTION_RTL, compose.activity.resources.configuration.layoutDirection)
        assertEquals("הגדרות", text(R.string.tab_settings))
        visitEverything("he")
        assertEquals("", cut.joinToString("\n"))
    }

    @Inject lateinit var navigator: app.ultron.assistant.core.Navigator
    @Inject lateinit var helperSettings: app.ultron.assistant.core.settings.SettingsStore
    @Inject lateinit var savedItems: app.ultron.assistant.core.saved.SavedItems
    @Inject lateinit var shelf: app.ultron.assistant.core.files.FileShelf
    @Inject lateinit var catchUp: app.ultron.assistant.core.messages.CatchUp
    @Inject lateinit var pictures: app.ultron.assistant.core.look.PictureTalk

    @Test fun `saved things, groups and pictures in both languages`() = kotlinx.coroutines.runBlocking {
        val now = System.currentTimeMillis()
        savedItems.add(app.ultron.assistant.core.saved.SavedItem(title = "Cafe Noa", text = "Best brunch in town", link = "https://instagram.com/cafenoa", address = "רחוב דיזנגוף 99, תל אביב", phone = "03-522 1234", price = "₪89", appName = "Instagram", savedAt = now), card = false)
        fun message(sender: String, text: String) = app.ultron.assistant.core.messages.ChatMessage(app = app.ultron.assistant.core.messages.ChatApp.WHATSAPP, person = "המשפחה", sender = sender, text = text, time = now, incoming = true, read = false)
        val messages = listOf(message("דנה", "אלעד, אתה מביא כיסאות?"), message("אבי", "נפגשים מחר ב-19:30"))
        catchUp.reports.value = listOf(app.ultron.assistant.core.messages.GroupReport(app.ultron.assistant.core.messages.ChatApp.WHATSAPP, "המשפחה", messages, now, app.ultron.assistant.core.messages.CatchUpRules.points(messages, listOf("אלעד"), java.time.LocalDateTime.now()), false))
        val jpeg = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GRAY) }.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        listOf(AppLanguage.ENGLISH to "en", AppLanguage.HEBREW to "he").forEach { (language, prefix) ->
            switchTo(language)
            compose.runOnUiThread { navigator.open("saved") }
            waitFor("Cafe Noa")
            picture("$prefix-saved")
            compose.runOnUiThread { navigator.open("catch_up") }
            waitFor(text(R.string.catch_up_remind))
            picture("$prefix-catch-up")
            shelf.found.value = app.ultron.assistant.core.files.FileKind.PDF to listOf(app.ultron.assistant.core.files.FoundFile("content://x/1", if (prefix == "he") "חשבונית דצמבר.pdf" else "Invoice December.pdf", "application/pdf", now))
            (fileFinder as app.ultron.assistant.FakeFiles).picked.apply { clear(); add("content://tree" to "Download") }
            compose.runOnUiThread { navigator.open("files") }
            waitFor(text(R.string.files_folders))
            picture("$prefix-files")
            helperSettings.update { it.copy(smartQuiet = true, quietPeople = setOf("Mom"), replyIdeas = true, replyApps = setOf("WHATSAPP"), replyPeople = setOf("*")) }
            (alerts as FakeAlerts).now.value = listOf(app.ultron.assistant.core.messages.Alert("q-$prefix", "com.whatsapp", "WhatsApp", if (prefix == "he") "דנה" else "Dana", listOf(app.ultron.assistant.core.messages.AlertLine("Dana", if (prefix == "he") "ראית את התמונות?" else "Did you see the photos?", now)), isMessage = true))
            quiet.seen((alerts as FakeAlerts).now.value)
            compose.runOnUiThread { navigator.open("held") }
            waitFor(if (prefix == "he") "דנה" else "Dana"); picture("$prefix-held")
            compose.runOnUiThread { navigator.open("quiet") }
            waitFor(text(R.string.quiet_every)); picture("$prefix-quiet")
            compose.runOnUiThread { navigator.open("replies") }
            waitFor(text(R.string.replies_everyone)); picture("$prefix-replies")
            chatMessages.add(message("Dana", if (prefix == "he") "מתי נפגשים?" else "When do we meet?").copy(person = "Dana$prefix", sender = "Dana$prefix"))
            replies.filled.value = app.ultron.assistant.core.messages.Filled(app.ultron.assistant.core.messages.ChatApp.WHATSAPP, "Dana$prefix", "")
            compose.runOnUiThread { navigator.open("messages") }
            waitFor(if (prefix == "he") "עוד מעט" else "Soon"); picture("$prefix-reply-ideas")
            (alerts as FakeAlerts).holding.clear()
            helperSettings.update { it.copy(smartQuiet = false, replyIdeas = false, sounds = true) }
            compose.runOnUiThread { navigator.open("settings/extras") }
            waitFor(text(R.string.extras))
            see(text(R.string.sound_think)); picture("$prefix-extras-sounds-on")
            helperSettings.update { it.copy(sounds = false) }
            helperSettings.update { it.copy(helperOn = true) }
            compose.runOnUiThread { navigator.open("settings/helper") }
            waitFor(text(R.string.helper_today))
            picture("$prefix-helper-on")
            helperSettings.update { it.copy(helperOn = false) }
            pictures.start(jpeg)
            pictures.ask("What does it say?", app.ultron.assistant.core.speech.Language.ENGLISH)
            compose.runOnUiThread { navigator.open("look") }
            waitFor(text(R.string.look_by_phone))
            picture("$prefix-look")
            compose.runOnUiThread { navigator.open("chat") }
            compose.mainClock.advanceTimeBy(1_000)
        }
        assertEquals("", cut.filterNot { "instagram.com" in it }.joinToString("\n"))
    }

    /** Every screen since stage 25, empty and switched off as after an update, and again in big text mode. */
    private fun newScreens(language: AppLanguage, prefix: String) {
        switchTo(language)
        for (big in listOf(false, true)) {
            runBlocking { helperSettings.update { it.copy(bigText = big) } }
            for (screen in NEWER) {
                compose.runOnUiThread { navigator.open("chat") }; compose.mainClock.advanceTimeBy(600)
                compose.runOnUiThread { navigator.open(screen) }; repeat(4) { compose.mainClock.advanceTimeBy(400); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
                picture("$prefix-${if (big) "big-" else ""}new-${screen.substringAfter('/')}")
            }
        }
        runBlocking { helperSettings.update { it.copy(bigText = false) } }
        assertEquals("", cut.joinToString("\n"))
    }
    private fun searching(language: AppLanguage, prefix: String, words: String) {
        switchTo(language)
        compose.runOnUiThread { navigator.open("settings/main") }; waitFor(text(R.string.settings_search)); compose.mainClock.advanceTimeBy(900)
        compose.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText(text(R.string.settings_search))).performTextInput(words)
        waitFor(text(R.string.sparks_title)); picture("$prefix-search")
        press(text(R.string.sparks_title))
        waitFor(text(R.string.sparks_note)); compose.mainClock.advanceTimeBy(900)
        // The page scrolled by itself, so the setting is on the screen.
        compose.onNodeWithText(text(R.string.sparks_title)).assertIsDisplayed()
        picture("$prefix-search-found")
    }
    @Test fun `a searched setting is shown on its page`() = searching(AppLanguage.ENGLISH, "en", "sparks")
    @Test fun `a searched setting is shown on its page in Hebrew`() = searching(AppLanguage.HEBREW, "he", "ניצוצות")

    @Test fun `the newer screens open in English, also in big text`() = newScreens(AppLanguage.ENGLISH, "en")
    @Test fun `the newer screens open in Hebrew, also in big text`() = newScreens(AppLanguage.HEBREW, "he")

    @Inject lateinit var noteBook: app.ultron.assistant.core.notes.Notes
    @Inject lateinit var talk: app.ultron.assistant.core.chat.ChatEngine
    @Inject lateinit var standbyDesk: app.ultron.assistant.ui.standby.StandbyDesk

    /** The same screens as after months of use, with long names, and the parts that only show with an answer. */
    private fun fullScreens(language: AppLanguage, prefix: String) {
        switchTo(language)
        val he = language == AppLanguage.HEBREW; val today = java.time.LocalDate.now()
        val long = if (he) "ארוחת ערב עם כל המשפחה של סבתא רחל בחיפה" else "Dinner with the whole family of grandma Rachel in Haifa"
        fun t(hebrew: String, english: String) = if (he) hebrew else english
        val habits = listOf(
            app.ultron.assistant.core.handy.Practice(t("לשתות מים", "Drink water"), 8, ask = java.time.LocalTime.of(20, 0), done = mapOf(today to 3, today.minusDays(1) to 8)),
            app.ultron.assistant.core.handy.Practice(t("לקרוא עשרה עמודים לפני השינה כל ערב", "Read ten pages before going to sleep every evening"), 1, done = (0L..12L).associate { today.minusDays(it) to 1 }), app.ultron.assistant.core.handy.Practice(t("חדר כושר", "Gym"), 3, true),
        )
        val nights = (0L..6L).map { today.minusDays(it) }.map { app.ultron.assistant.core.handy.Night(it, it.minusDays(1).atTime(23, 10), it.atTime(7, 5)) }
        runBlocking {
            helperSettings.update {
                it.copy(
                    practicesOn = true, practices = app.ultron.assistant.core.handy.Practices.write(habits), countdownsOn = true, countdowns = app.ultron.assistant.core.handy.Countdowns.write(listOf(app.ultron.assistant.core.handy.Countdown(long, today.plusDays(120).atTime(19, 30)))),
                    datesOn = true, keptDates = app.ultron.assistant.core.handy.KeptDates.write(listOf(app.ultron.assistant.core.handy.KeptDate(t("יום השנה שלנו", "Our anniversary"), false, 6, 12, true, true), app.ultron.assistant.core.handy.KeptDate(long, true, 5, 15, true, false))),
                    snippetsOn = true, snippets = app.ultron.assistant.core.dictation.Snippets.write(listOf(app.ultron.assistant.core.dictation.Snippet(t("הכתובת שלי", "my address"), "Herzl 12, apartment 3\nTel Aviv\nIsrael"), app.ultron.assistant.core.dictation.Snippet(long.take(40), long.repeat(12)))),
                    whosWho = true, relatives = app.ultron.assistant.core.names.Relatives.write(mapOf(app.ultron.assistant.core.names.Relation.MOTHER to t("אמא", "Mom"), app.ultron.assistant.core.names.Relation.BEST_FRIEND to long)), sleepLearn = true, sleepNights = app.ultron.assistant.core.handy.SleepTimes.write(nights),
                    saidNames = setOf("Siobhan\tShivon", "${long.take(50)}\tshort"), callNames = true, callName = t("קפטן", "Captain"), levels = true, translateIn = true, translateApps = setOf("WHATSAPP"), translatePeople = setOf(long, t("דני", "Dani")),
                    ownPersonas = app.ultron.assistant.core.persona.OwnPersona(t("פיראט זקן ועצבני", "A grumpy old pirate"), long, listOf("Arr", long), 0, 2, 0x2D7DF0).write(),
                )
            }
            for (i in 1..4) noteBook.add(if (i == 2) long.repeat(6) else "$long $i", null)
        }
        for (screen in listOf("habits", "dates", "snippets", "relatives", "sleep_times", "saidnames", "persona", "translate_from", "levels", "notes")) {
            compose.runOnUiThread { navigator.open("chat") }; compose.mainClock.advanceTimeBy(600)
            compose.runOnUiThread { navigator.open(screen) }; repeat(4) { compose.mainClock.advanceTimeBy(400); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
            picture("$prefix-full-$screen")
        }
        // Parts that need an answer or a charger are laid over the app.
        fun over(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
            val view = androidx.compose.ui.platform.ComposeView(compose.activity).apply { setContent { app.ultron.assistant.ui.theme.UltronTheme { content() } } }
            compose.runOnUiThread { compose.activity.addContentView(view, android.view.ViewGroup.LayoutParams(-1, -1)) }
            repeat(4) { compose.mainClock.advanceTimeBy(400); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
            picture("$prefix-$name"); compose.runOnUiThread { (view.parent as android.view.ViewGroup).removeView(view) }
        }
        val now = java.time.LocalDateTime.now()
        for ((page, cards) in listOf("SUN" to "24°", "RAIN" to "12°", "SNOW" to "-2°", "TIMER" to "300", "EVENT" to "24", "COUNTDOWN" to "171", "RATE" to "1,250,000 USD = 4,567,500.40 ILS", "ROUTINE" to "").chunked(4).withIndex()) over("full-cards${page + 1}") {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).padding(16.dp)) {
                for ((kind, value) in cards)
                    app.ultron.assistant.ui.chat.AnswerCardView(app.ultron.assistant.core.chat.AnswerCard(app.ultron.assistant.core.chat.CardKind.valueOf(kind), value, now.plusSeconds(300)), listOf(app.ultron.assistant.core.schedule.Scheduled(id = 7, kind = Kind.TIMER, at = System.currentTimeMillis() + 200_000, seconds = 300))) {}
            }
        }
        runBlocking { scheduler.plan(Kind.REMINDER, now.plusHours(2), label = long) }
        over("full-standby") { app.ultron.assistant.ui.standby.Standby(talk, standbyDesk, {}, {}) }
        assertEquals("", cut.joinToString("\n"))
    }
    @Test fun `the newer screens hold a lot of data in English`() = fullScreens(AppLanguage.ENGLISH, "en")
    @Test fun `the newer screens hold a lot of data in Hebrew`() = fullScreens(AppLanguage.HEBREW, "he")

    @Test fun `large text fits in English`() = largeText(AppLanguage.ENGLISH, "en-large")
    @Test fun `large text fits in Hebrew`() = largeText(AppLanguage.HEBREW, "he-large")

    /** Text at 160%, more than most people choose. Every screen must still work, with nothing cut off. */
    private fun largeText(language: AppLanguage, prefix: String) {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f)
        try {
            switchTo(language)
            assertEquals(1.6f, compose.activity.resources.configuration.fontScale)
            visitEverything(prefix)
            setupSteps(prefix)
            assertEquals("", cut.joinToString("\n"))
        } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    @Test fun `the first start can be walked through and skipped in both languages`() {
        listOf(AppLanguage.ENGLISH to "en", AppLanguage.HEBREW to "he").forEach { (language, prefix) -> switchTo(language); setupSteps(prefix) }
        assertEquals("", cut.joinToString("\n"))
        compose.runOnUiThread { setup.show() }
        waitFor(text(R.string.setup_hello))
        compose.onNodeWithText(text(R.string.setup_later)).performClick()
        waitFor(text(R.string.tab_chat))
        assertEquals(false, setup.open.value)
    }

    private fun setupSteps(prefix: String) {
        compose.runOnUiThread { setup.show() }
        waitFor(text(R.string.setup_hello))
        val steps = app.ultron.assistant.ui.setup.SETUP_STEPS
        repeat(steps) { step ->
            waitFor(text(R.string.setup_step, step + 1, steps))
            compose.mainClock.advanceTimeBy(500)
            picture("$prefix-setup-${step + 1}")
            val next = listOf(R.string.setup_start, R.string.setup_skip, R.string.next).first { compose.onAllNodes(hasText(text(it)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(text(next)) and hasClickAction()).performClick()
        }
        waitFor(text(R.string.tab_chat))
    }

    @Test fun `no permissions, no internet, locked - every command answers and none breaks`() = runBlocking {
        val now = scheduler.localNow()
        val bad = mutableListOf<String>()
        var asked = 0
        fun samples(phrase: app.ultron.assistant.core.command.Phrase) = Regex("""\{\w+:(\w+)}""").replace(phrase.sentences.first()) { mapOf("number" to "40", "duration" to "5 minutes", "span" to "5 minutes", "time" to "7:30", "when" to "tomorrow", "days" to "every day")[it.groupValues[1]] ?: "zorba" }
        // Kids Mode blocks everything after it, and has its own test.
        commands.phrases.filter { it.action != "kids_on" && it.language == app.ultron.assistant.core.speech.Language.ENGLISH }.distinctBy { it.action }.forEach { phrase ->
            commands.parse(samples(phrase), now).forEach { call ->
                // The same as from the AI: nobody confirmed anything.
                val result = registry.run(call.id, call.arguments)
                val definition = registry.find(call.id)!!
                asked++
                if (result is app.ultron.assistant.core.action.ActionResult.InvalidArguments || result is app.ultron.assistant.core.action.ActionResult.UnknownAction) bad += "${call.id}: $result"
                if (result is app.ultron.assistant.core.action.ActionResult.Failed && result.reason.english.startsWith("Something went wrong")) bad += "${call.id}: broke"
                if (definition.requiredPermissions.any { !deviceState.isGranted(it) } && result !is app.ultron.assistant.core.action.ActionResult.PermissionsMissing) bad += "${call.id} ran without its permission: $result"
            }
        }
        assertEquals("", bad.joinToString("\n"))
        println("Commands tried with nothing allowed: $asked")
    }

    @Inject lateinit var diagnostics: app.ultron.assistant.core.backup.Diagnostics
    @Inject lateinit var keys: app.ultron.assistant.core.security.ApiKeyStore
    @Inject lateinit var people: app.ultron.assistant.core.profile.Profiles

    @Test fun `the feedback text never holds the key or an error's words`() = runBlocking {
        keys.save("AIzaVerySecretKey123")
        app.ultron.assistant.core.ErrorLog.start(compose.activity.cacheDir)
        app.ultron.assistant.core.ErrorLog.note("chat", IllegalStateException("Dana wrote AIzaVerySecretKey123"))
        app.ultron.assistant.core.Speed.run {
            start(compose.activity)
            listOf(900L, 100L, 400L).forEach { note(app.ultron.assistant.core.Speed.Kind.CLOUD, it) }
            battery(90, false, 1_000); battery(84, false, 1_000 + 8 * 3_600_000)
        }
        val text = diagnostics.text()
        assertEquals(text, true, "Gemini: 400 ms (middle of 3, 100 to 900)" in text && "8.0 hours, 90% to 84%" in text)
        assertEquals(text, true, "Gemini key: saved" in text && "IllegalStateException" in text && "Ultron " in text)
        listOf("AIza", "Secret", "Dana").forEach { assertEquals(it, false, it in text) }
    }

    @Inject lateinit var testBook: app.ultron.assistant.core.phonetest.PhoneTestBook

    @Test fun `the phone test goes on where it stopped, and gives a report`() {
        val first = app.ultron.assistant.core.phonetest.PHONE_TESTS[0].title
        val second = app.ultron.assistant.core.phonetest.PHONE_TESTS[1].title
        testBook.startOver()
        switchTo(AppLanguage.ENGLISH)
        tap(R.string.tab_settings)
        tap(R.string.phone_test)
        see(first.english)
        tap(R.string.phone_test_broken)
        see(second.english)
        tap(R.string.phone_test_works)
        assertEquals(setOf("update", "language"), testBook.results.value.keys)
        waitFor("Screen control is connected")
        picture("en-phone-test-second")
        tap(R.string.phone_test_copy)
        waitFor("DOESN'T WORK\n- update: Update", part = true)
        waitFor("Recent errors:", part = true)
        picture("en-phone-test-report")
        testBook.startOver()
    }

    @Test fun `Kids Mode replaces the whole app, in both languages`() {
        val child = people.add("", app.ultron.assistant.core.profile.ProfileKind.KID)
        for (language in listOf(AppLanguage.ENGLISH, AppLanguage.HEBREW)) {
            switchTo(language)
            runBlocking { people.choose(child.id, language) }
            waitFor(text(R.string.kids_talk))
            picture((if (language == AppLanguage.HEBREW) "he" else "en") + "-kids")
            compose.onNodeWithText(text(R.string.tab_settings)).assertDoesNotExist()
            tap(R.string.kids_leave) // The fake owner check says no.
            waitFor(text(R.string.kids_talk))
            runBlocking { people.choose(app.ultron.assistant.core.profile.OWNER, language) }
        }
    }

    @Test fun `every phrase has a real action, and every action has phrases`() {
        val memory = setOf("memory_forget")
        // Only for when nobody can be asked.
        assertEquals(true, commands.loosePhrases.any { it.action == "know_about" })
        assertEquals(commands.phrases.map { it.action }.toSet() + "know_about", registry.definitions.map { it.id }.toSet() - memory - "cannot_do" - "if_then_create" - "later_add" - "promise_remind" - "did_you_mean" - "message_schedule")
    }

    @Test fun `every value in the phrase files is one the action accepts`() {
        val actions = registry.definitions.associateBy { it.id }
        val wrong = commands.phrases.flatMap { phrase ->
            val names = actions.getValue(phrase.action).parameters.map { it.name }.toSet()
            (phrase.constants.keys + Regex("""\{(\w+):""").findAll(phrase.sentences.first()).map { it.groupValues[1] }.filterNot { it.startsWith("_") }).filter { it !in names }.map { "${phrase.action}: $it" }
        }
        assertEquals(emptyList<String>(), wrong.distinct())
    }

    @Test fun `switching language keeps the open screen`() {
        switchTo(AppLanguage.ENGLISH)
        tap(R.string.tab_settings)
        tap(R.string.language_hebrew)
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            text(R.string.language) == "שפה"
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("שפה").assertIsDisplayed()
        assertEquals(AppLanguage.HEBREW, AppLanguage.current())
    }

    /** Draws the widgets the way the home screen does, and saves pictures of them. */
    @Test @Config(qualifiers = "iw-w360dp-h780dp-xhdpi") fun `widgets show their buttons and keep private answers away`() {
        val now = app.ultron.assistant.core.settings.UltronSettings()
        fun draw(name: String, views: android.widget.RemoteViews, height: Int): android.view.View {
            val view = views.apply(compose.activity, android.widget.FrameLayout(compose.activity))
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 640, height)
            val picture = android.graphics.Bitmap.createBitmap(640, height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            return view
        }
        val buttons = draw("he-widget-buttons", quick.buttons(now), 140)
        assertEquals(android.view.View.VISIBLE, buttons.findViewById<android.view.View>(R.id.action4).visibility)
        assertEquals(android.view.View.GONE, draw("he-widget-one", quick.buttons(now.copy(quickActions = listOf("weather", "no_such_action"))), 140).findViewById<android.view.View>(R.id.action2).visibility)
        draw("he-widget-chat", quick.chat("עכשיו בחיפה 14 מעלות, מרגיש כמו 11. היום גשם."), 300)
        assertEquals(3, quick.notification(now).actions.size)
        assertEquals(android.app.Notification.VISIBILITY_PUBLIC, quick.notification(now).visibility)
        runBlocking { assertEquals(null, quick.pressed("something_else")) }
        // A button never holds something that needs a question first.
        assertEquals(emptyList<String>(), app.ultron.assistant.ui.quick.QuickSurfaces.fitting(registry).filter { it.needsConfirmation }.map { it.id })
    }

    private companion object {
        val NEWER = listOf("chat", "levels", "habits", "notes", "own_voice", "learn_people", "sleep_times", "data_use", "translate_from", "scheduled", "snippets", "usual_apps", "stickers", "dates", "own_wake", "events", "qr", "diary", "relatives", "persona", "saidnames", "looks", "driving", "settings/main", "settings/extras", "settings/privacy")
    }
}
