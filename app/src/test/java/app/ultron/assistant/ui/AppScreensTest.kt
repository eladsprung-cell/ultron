package app.ultron.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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
import app.ultron.assistant.MainActivity
import app.ultron.assistant.R
import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeBrain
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
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @BindValue val source: ReleaseSource = object : ReleaseSource {
        override suspend fun latest() = Release(AppVersion(99, 0, 0), "https://github.com/x", 12_000_000, "ab")
        override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) = Unit
    }

    private fun message(text: String, minute: Int, incoming: Boolean) =
        ChatMessage(minute.toLong(), ChatApp.SMS, "אמא", if (incoming) "אמא" else "", text, 1_800_000_000_000 + minute * 60_000, incoming, true)

    private val fakeBrain = FakeBrain()
    @BindValue val brain: Brain = fakeBrain
    @BindValue val secrets: SecretBox = FakeSecretBox()
    @BindValue val ears: SpeechToText = FakeEars()
    @BindValue val speaker: Speaker = FakeSpeaker()
    @BindValue val contacts: Contacts = FakeContacts()
    @BindValue val clock: AlarmClock = FakeAlarmClock()
    @BindValue val fields: TextFields = FakeField()
    @BindValue val sender: Sender = FakeSender()
    @BindValue val alerts: Alerts = FakeAlerts()
    @BindValue val smsBox: SmsBox = FakeSmsBox(
        mapOf("אמא" to listOf(message("מתי מגיעים?", 1, true), message("עוד עשר דקות", 2, false), message("Great, see you soon", 3, true))),
    )
    @BindValue val messageSender: MessageSender = FakeMessageSender()
    @BindValue val screen: Screen = NoScreen()
    @BindValue val links: LinkOpener = LinkOpener { _, _ -> false }
    @BindValue val web: app.ultron.assistant.core.info.Web = app.ultron.assistant.FakeWeb()
    @BindValue @JvmField val hearing: app.ultron.assistant.core.offline.HearingEngine = app.ultron.assistant.FakeHearing()
    @BindValue @JvmField val microphone: app.ultron.assistant.core.offline.Microphone = object : app.ultron.assistant.core.offline.Microphone { override fun sound() = kotlinx.coroutines.flow.emptyFlow<ShortArray>() }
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
    @BindValue val translator: app.ultron.assistant.core.translate.Translator = app.ultron.assistant.FakeTranslator()
    @BindValue val recorder: RecorderScreen = NoRecorder()
    @Inject lateinit var quick: app.ultron.assistant.ui.quick.QuickSurfaces
    @Inject lateinit var scheduler: Scheduler
    @Inject lateinit var lists: Lists
    @Inject lateinit var registry: ActionRegistry
    @Inject lateinit var commands: CommandEngine
    @BindValue val interrupt: VoiceInterrupt = object : VoiceInterrupt { override suspend fun awaitVoice() = false }

    @Before fun inject() = hilt.inject()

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
            "מה זה YouTube?" to "אתר סרטונים של Google. אפשר לצפות בו בחינם."
        } else {
            "What is YouTube?" to "A video site by Google. Watching is free."
        }
        fakeBrain.script = { emit(BrainEvent.Text(answer)) }
        compose.onNode(hasSetTextAction()).performTextInput(question)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription(text(R.string.chat_send)).performClick()
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithContentDescription(text(R.string.chat_retry)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(answer).assertIsDisplayed()
        picture("$prefix-chat-answer")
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
            compose.onAllNodesWithText(text(R.string.capabilities_count, registry.definitions.size)).fetchSemanticsNodes().isNotEmpty()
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
        compose.onNodeWithText(text(R.string.chat_hello)).assertIsDisplayed()
        picture("$prefix-chat")
        chat(prefix)
        listsTab(prefix)
        tap(R.string.tab_messages)
        compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText("אמא").fetchSemanticsNodes().isNotEmpty() }
        picture("$prefix-messages")
        compose.onNodeWithText("אמא").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.mainClock.advanceTimeByFrame(); compose.onAllNodesWithText("עוד עשר דקות").fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(500)
        picture("$prefix-messages-chat")
        tap(R.string.tab_chat)

        tap(R.string.tab_settings)
        compose.onNodeWithText(text(R.string.language)).assertIsDisplayed()
        picture("$prefix-settings")

        listOf(
            Triple(R.string.settings_brain, R.string.key_open_studio, "brain"),
            Triple(R.string.settings_offline, R.string.offline_works_title, "offline"),
            Triple(R.string.routines, R.string.routines_none, "routines"),
            Triple(R.string.proactive, R.string.proactive_how, "proactive"),
            Triple(R.string.profiles, R.string.profiles_how, "profiles"),
            Triple(R.string.backup, R.string.backup_what, "backup"),
            Triple(R.string.feedback, R.string.feedback_how, "feedback"),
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
            compose.onNodeWithText(text(expected)).assertIsDisplayed()
            if (link == R.string.feedback) waitFor("Recent errors:", part = true)
            picture("$prefix-$name")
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
    }

    @Test fun `every screen works in Hebrew, right to left`() {
        switchTo(AppLanguage.HEBREW)
        assertEquals(View.LAYOUT_DIRECTION_RTL, compose.activity.resources.configuration.layoutDirection)
        assertEquals("הגדרות", text(R.string.tab_settings))
        visitEverything("he")
    }

    @Inject lateinit var diagnostics: app.ultron.assistant.core.backup.Diagnostics
    @Inject lateinit var keys: app.ultron.assistant.core.security.ApiKeyStore
    @Inject lateinit var people: app.ultron.assistant.core.profile.Profiles

    @Test fun `the feedback text never holds the key or an error's words`() = runBlocking {
        keys.save("AIzaVerySecretKey123")
        app.ultron.assistant.core.ErrorLog.start(compose.activity.cacheDir)
        app.ultron.assistant.core.ErrorLog.note("chat", IllegalStateException("Dana wrote AIzaVerySecretKey123"))
        val text = diagnostics.text()
        assertEquals(text, true, "Gemini key: saved" in text && "IllegalStateException" in text && "Ultron " in text)
        listOf("AIza", "Secret", "Dana").forEach { assertEquals(it, false, it in text) }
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
        val memory = setOf("memory_remember", "memory_list", "memory_forget")
        assertEquals(commands.phrases.map { it.action }.toSet(), registry.definitions.map { it.id }.toSet() - memory)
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
}
