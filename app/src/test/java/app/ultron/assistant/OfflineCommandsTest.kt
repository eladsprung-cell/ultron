package app.ultron.assistant

import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeContacts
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
import app.ultron.assistant.core.dictation.Sender
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.RecorderScreen
import app.ultron.assistant.core.messages.SmsBox
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.schedule.AlarmClock
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.VoiceInterrupt
import app.ultron.assistant.core.update.AppVersion
import app.ultron.assistant.core.update.Release
import app.ultron.assistant.core.update.ReleaseSource
import app.ultron.assistant.di.ServicesModule
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Looper
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.offline.LocalSpeech
import app.ultron.assistant.core.offline.OfflineEar
import app.ultron.assistant.core.offline.PhoneLanguages
import app.ultron.assistant.core.offline.SwitchingSpeech
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.BothLanguages
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowCameraCharacteristics

/**
 * The user's bug: "when I'm offline, nothing works, not even typed commands". The whole app runs here with no
 * internet. The AI breaks the test when anything asks it, so every command must work with the phone alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = dagger.hilt.android.testing.HiltTestApplication::class)
@HiltAndroidTest
@UninstallModules(ServicesModule::class)
class OfflineCommandsTest {
    @get:Rule val hilt = HiltAndroidRule(this)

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
    private lateinit var realEars: SpeechToText
    @BindValue val ears: SpeechToText = object : SpeechToText { override fun listen(options: app.ultron.assistant.core.speech.ListenOptions) = realEars.listen(options) }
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
    private val sherpa = app.ultron.assistant.FakeHearing()
    @BindValue @JvmField val hearing: app.ultron.assistant.core.offline.HearingEngine = sherpa
    @BindValue @JvmField val microphone: app.ultron.assistant.core.offline.Microphone = object : app.ultron.assistant.core.offline.Microphone { override fun sound() = kotlinx.coroutines.flow.flow { while (true) { emit(ShortArray(1_600)); kotlinx.coroutines.yield() } } }
    private val phone = app.ultron.assistant.FakePhoneHearing(app.ultron.assistant.core.offline.PhoneLanguages(emptyMap(), emptyMap()))
    @BindValue val phoneHearing: app.ultron.assistant.core.offline.PhoneHearing = phone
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
    @BindValue val interrupt: VoiceInterrupt = object : VoiceInterrupt { override suspend fun awaitVoice() = false }
    @BindValue val closer: app.ultron.assistant.core.control.AppCloser = app.ultron.assistant.FakeCloser()
    @Inject lateinit var scheduler: Scheduler
    @Inject lateinit var lists: Lists
    @Inject lateinit var engine: ChatEngine
    @Inject lateinit var device: DeviceState
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var local: LocalSpeech
    @Inject lateinit var both: BothLanguages

    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    private val sound get() = context.getSystemService(AudioManager::class.java)
    private val cameras get() = context.getSystemService(CameraManager::class.java)

    /** The phone's recognizer, which needs its servers. */
    private var androidAsked = mutableListOf<ListenOptions>()
    private var androidSays: (ListenOptions) -> SpeechEvent = { SpeechEvent.Failed(SpeechError.FAILED) }
    private val phoneEars = object : SpeechToText { override fun listen(options: ListenOptions) = kotlinx.coroutines.flow.flow { androidAsked += options; emit(androidSays(options)) } }

    @Before fun start() {
        val camera = ShadowCameraCharacteristics.newCameraCharacteristics()
        shadowOf(camera).set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        shadowOf(camera).set(CameraCharacteristics.LENS_FACING, CameraCharacteristics.LENS_FACING_BACK)
        shadowOf(cameras).addCamera("0", camera)
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).setDefaultNetworkActive(false)
        context.getSystemService(ConnectivityManager::class.java).let { net -> net.activeNetwork?.let { shadowOf(net).setNetworkCapabilities(it, null) } }
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context).grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.POST_NOTIFICATIONS)
        install("com.whatsapp", "WhatsApp")
        install("com.google.android.youtube", "YouTube")
        hilt.inject()
        realEars = SwitchingSpeech(phoneEars, local, settings, device, both, phone)
        fakeBrain.script = { throw AssertionError("The AI was asked without internet") }
        assertFalse(device.isOnline())
        runBlocking { settings.update { it.copy(followUpSeconds = 0) } }
    }

    private fun install(id: String, name: String) {
        val packages = shadowOf(context.packageManager)
        val main = android.content.ComponentName(id, "$id.Main")
        packages.installPackage(android.content.pm.PackageInfo().apply { packageName = id; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = id; this.name = name; nonLocalizedLabel = name } })
        packages.addActivityIfNotPresent(main).nonLocalizedLabel = name
        packages.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun settle() {
        val end = System.currentTimeMillis() + 20_000
        do { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); Thread.sleep(5) } while (engine.state.value.run { working || listening || thinking } && System.currentTimeMillis() < end)
        repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertFalse("still busy", engine.state.value.working)
    }

    private fun type(text: String): String { engine.send(text); settle(); return engine.state.value.reply.orEmpty() }

    /** Says it to the microphone. Only [language] is installed. */
    private fun speak(text: String, language: Language): String {
        sherpa.languages.clear(); sherpa.languages += language
        sherpa.script = listOf(8_000 to text)
        engine.listen()
        settle()
        return engine.state.value.reply.orEmpty()
    }

    /** Nothing was set yet at the start. */
    private fun torch() = runCatching { shadowOf(cameras).getTorchMode("0") }.getOrDefault(false)
    private fun level() = sound.getStreamVolume(AudioManager.STREAM_MUSIC)
    private fun count(kind: Kind) = runBlocking { scheduler.items.first().count { it.kind == kind } }
    private fun items() = runBlocking { lists.items.first().map { it.text } }

    /** The same things typed and spoken, and what really changed in the phone. */
    private fun everything(language: Language, say: (String) -> String) {
        val hebrew = language == Language.HEBREW
        fun s(english: String, other: String) = if (hebrew) other else english
        say(s("Turn on the flashlight", "תדליק את הפנס")); assertTrue(torch())
        say(s("flash off", "תכבה את הפנס")).let { assertFalse(it, torch()) }
        val timers = count(Kind.TIMER); val alarms = count(Kind.ALARM)
        say(s("set timer 5 minutes", "תעשה טיימר 20 דקות")); assertEquals(timers + 1, count(Kind.TIMER))
        say(s("I need to wake up at 7", "תעיר אותי בשבע")); assertEquals(alarms + 1, count(Kind.ALARM))
        sound.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        say(s("more volume", "תגביר את העוצמה")); assertTrue(level() > 5)
        sound.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        say(s("sound down", "תוריד את העוצמה")); assertTrue(level() < 5)
        for ((text, id) in listOf(s("open WhatsApp", "תפתח וואטסאפ") to "com.whatsapp", s("youtube", "יוטיוב") to "com.google.android.youtube")) {
            while (shadowOf(context).nextStartedActivity != null) Unit
            val reply = say(text)
            assertEquals("$text: $reply", id, shadowOf(context).nextStartedActivity?.component?.packageName)
        }
        val milk = items().size
        say(s("add milk", "תוסיף חלב לרשימה")); assertEquals(milk + 1, items().size)
        val shown = say(s("shopping list", "מה יש ברשימה")); assertTrue(shown, s("milk", "חלב") in shown)
        assertTrue(fakeBrain.requests.isEmpty())
    }

    @Test fun `typed English works without internet`() = everything(Language.ENGLISH, ::type)
    @Test fun `typed Hebrew works without internet`() = everything(Language.HEBREW, ::type)
    @Test fun `spoken English works without internet`() = everything(Language.ENGLISH) { speak(it, Language.ENGLISH) }
    @Test fun `spoken Hebrew works without internet`() = everything(Language.HEBREW) { speak(it, Language.HEBREW) }

    @Test fun `a sentence that leans on the one before works`() {
        fun torch() = shadowOf(cameras).getTorchMode("0")
        type("turn on the flashlight"); assertTrue(torch())
        type("turn it off"); assertFalse(torch())
        type("תדליק אותו שוב"); assertTrue(torch())
        type("תוסיף חלב לרשימה"); type("וביצים")
        assertTrue(runBlocking { lists.findItem("shopping", "ביצים") } != null)
        assertTrue("16" in type("how much is 5 plus 3").let { type("times 2") })
        type("מה השעה בטוקיו"); assertTrue("לונדון" in type("ובלונדון?"))
    }

    @Test fun `it says exactly which small file is missing, and nothing big`() {
        engine.listen(); settle()
        val state = engine.state.value
        assertEquals(SpeechError.OFFLINE, state.speechError)
        assertEquals(setOf(Language.HEBREW, Language.ENGLISH), state.missingHearing.toSet())
        assertTrue("a recognizer that cannot work was asked", androidAsked.isEmpty())
        state.missingHearing.forEach { assertTrue(app.ultron.assistant.core.offline.hearingModel(it).size < 50_000_000) }
        // Typing still works right after it, and closes the message.
        type("turn on the flashlight")
        assertTrue(engine.state.value.missingHearing.isEmpty() && engine.state.value.speechError == null)
    }

    @Test fun `the phone's own recognizer is used when it has the language`() {
        phone.known = PhoneLanguages(mapOf(Language.ENGLISH to OfflineEar.ON_DEVICE), emptyMap())
        androidSays = { SpeechEvent.Final("turn on the flashlight") }
        engine.listen(); settle()
        assertEquals(OfflineEar.ON_DEVICE, androidAsked.single().offline)
        assertTrue(torch())
    }

    @Test fun `a phone that does not tell is tried, and then the file is offered`() {
        phone.known = null
        runBlocking { settings.update { it.copy(speechLanguage = app.ultron.assistant.core.settings.SpeechLanguage.HEBREW) } }
        engine.listen(); settle()
        assertEquals(1, androidAsked.size)
        assertEquals(listOf(Language.HEBREW), engine.state.value.missingHearing)
    }

    @Test fun `a slip of the finger is asked about first`() {
        engine.send("turn on the flashligt")
        val end = System.currentTimeMillis() + 20_000
        while (engine.state.value.question == null && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertTrue("no question: ${engine.state.value}", engine.state.value.question != null)
        assertTrue(engine.state.value.question!!.text.english, "turn on the flashlight" in engine.state.value.question!!.text.english)
        assertFalse(torch())
        engine.answerQuestion(0); settle()
        assertTrue(torch())
    }

    @Test fun `what and who are answered from the encyclopedia on the phone`() {
        fakeBrain.script = { throw app.ultron.assistant.core.brain.BrainException(app.ultron.assistant.core.brain.BrainError.OFFLINE) }
        assertTrue("relativity" in type("Who was Einstein"))
        assertTrue("מסה" in type("מה זה כבידה"))
    }

    @Test fun `a real question says that there is no internet`() {
        fakeBrain.script = { throw app.ultron.assistant.core.brain.BrainException(app.ultron.assistant.core.brain.BrainError.OFFLINE) }
        for (question in listOf("Rome", "למה השמיים כחולים", "who is winning the game right now")) {
            val reply = type(question)
            assertTrue(reply, "internet" in reply || "אינטרנט" in reply)
        }
    }
}
