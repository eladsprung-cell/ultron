package app.ultron.assistant.core.settings

import kotlinx.coroutines.flow.combine
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.profile.CurrentProfile
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.watch.WatchVoice
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class BriefingPart(val private: Boolean = false) { WEATHER, CALENDAR(true), REMINDERS(true), NEWS }

/** How much Ultron reads aloud from notifications while the phone is locked. */
enum class LockedReading { OFF, NAMES, FULL }

/** Who turns speech into text. AUTO is the phone's recognizer, and Ultron's own without internet. */
enum class HearWith { AUTO, ANDROID, ULTRON }

/** Who answers in the chat. */
enum class ThinkWith { AUTO, CLOUD, PHONE }

enum class SpeechLanguage { AUTO, HEBREW, ENGLISH }

/** How long the AI's answers are. [manner] tells it. Ready-made sentences stay as they are. */
enum class AnswerLength(val hebrew: String, val english: String, val manner: String) {
    NORMAL("רגיל", "Normal", ""),
    SHORT("קצר", "Shorter", " The user asked for shorter answers: one short sentence, two at most."),
    LONG("להסביר יותר", "Explain more", " The user asked for longer answers: explain the reasons and give an example, in up to eight sentences, even where another line asks for short answers."),
    ONLY("רק התשובה", "Just the answer", " The user wants just the answer: a few words or one number, with no introduction, explanation or question."),
}

/** Switches of the Smart extras page. A block of their own, because Java allows only 255 values in the constructor and copy of [UltronSettings]. New switches go here. */
data class ExtraSwitches(
    /** One notification for every new version. */
    val updateNews: Boolean = true,
    /** Names of [app.ultron.assistant.core.helper.OfferKind] that the user turned off. */
    val helperOff: Set<String> = emptySet(),
    val bootShow: Boolean = false,
    /** The screen saver while charging. */
    val standby: Boolean = false,
    val standbySide: Boolean = true,
    val dayPlans: Boolean = false,
    val callControls: Boolean = false,
    /** Hear "Hey Ultron" during a call. */
    val callWake: Boolean = false,
    val appSearch: Boolean = false,
    val sayNames: Boolean = false,
    val subtitles: Boolean = false,
    val notebook: Boolean = false,
    val followReminders: Boolean = false,
    val closeApps: Boolean = false,
    val corePlay: Boolean = false,
    val coreDance: Boolean = false,
    val screenRecord: Boolean = false,
    val qrCodes: Boolean = false,
    val saveContacts: Boolean = false,
    val nightLook: Boolean = false,
    val nightBySun: Boolean = false,
    val chargeShow: Boolean = false,
    val bluetoothVoice: Boolean = false,
    val autoScroll: Boolean = false,
    val findApps: Boolean = false,
    val edgeGlow: Boolean = false,
    val sleepTimer: Boolean = false,
    val sendPlace: Boolean = false,
    val sideBySide: Boolean = false,
    val coreTilt: Boolean = false,
    val whisperMode: Boolean = false,
    val whisperNights: Boolean = false,
    val silenceMeeting: Boolean = false,
    val silenceVibrate: Boolean = false,
    val stayAwake: Boolean = false,
    val topicBack: Boolean = false,
    val fixWriting: Boolean = false,
    val coreFeelings: Boolean = false,
    val declineText: Boolean = false,
    val twoGuesses: Boolean = false,
    val askHelp: Boolean = false,
    val hapticsOn: Boolean = false,
    val timerRings: Boolean = false,
    val shakeTalk: Boolean = false,
    val flipQuiet: Boolean = false,
    val gesturesDark: Boolean = false,
    val boredOn: Boolean = false,
    val giftsOn: Boolean = false,
    val hudOn: Boolean = false,
    val tonesOn: Boolean = false,
    val trailOn: Boolean = false,
    val usualAppOn: Boolean = false,
    val promisesOn: Boolean = false,
    val stickersOn: Boolean = false,
    val findOnPage: Boolean = false,
    val mirrorOn: Boolean = false,
    val outsideNotes: Boolean = false,
    val podcastsOn: Boolean = false,
    val humOn: Boolean = false,
    val touchSparks: Boolean = false,
    val dataOn: Boolean = false,
    val screenCall: Boolean = false,
    val lastDownload: Boolean = false,
    val whoseNumber: Boolean = false,
    val bigTextDriving: Boolean = false,
)

data class UltronSettings(
    val model: String? = null,
    val shareMemories: Boolean = false,
    val speechLanguage: SpeechLanguage = SpeechLanguage.AUTO,
    /** AUTO answers in the language of the question. */
    val answerLanguage: SpeechLanguage = SpeechLanguage.AUTO,
    val silenceSeconds: Int = 2,
    val speakTypedReplies: Boolean = false,
    val interruptByVoice: Boolean = false,
    /** For how many seconds Ultron listens again after a spoken answer, without the wake word. 0 is off. */
    val followUpSeconds: Int = 8,
    val personality: Personality = Personality.SERIOUS,
    /** Whether Ultron may curse. Only the user turns it on. */
    val strongLanguage: Boolean = false,
    /** The core moves with voices, music and the battery. */
    val livingCore: Boolean = true,
    val speechRate: Float = 1f,
    val robotic: Boolean = false,
    val voicePitch: Float = 1f,
    val voiceEcho: Boolean = false,
    val voiceDeep: Boolean = false,
    val floatingCore: Boolean = false,
    val hebrewVoice: String? = null,
    val englishVoice: String? = null,
    val wakeOn: Boolean = false,
    val wakePhrases: Set<String> = setOf("hey_ultron", "hey_ultron_he"),
    /** 0 to 1. */
    val wakeSensitivity: Float = 0.5f,
    val wakeSound: Boolean = true,
    val wakeVibration: Boolean = true,
    val wakeOnlyCharging: Boolean = false,
    /** Hours from 0 to 23. The same hour twice means no quiet hours. */
    val quietFrom: Int = 0,
    val quietTo: Int = 0,
    /** Stops listening below this battery level. 0 means never. */
    val wakeMinBattery: Int = 15,
    /** The small microphone button above the keyboard. */
    val dictationButton: Boolean = false,
    /** Apps whose notifications Ultron ignores. */
    val mutedApps: Set<String> = emptySet(),
    /** Null until the user answered the question. */
    val alertsToCloud: Boolean? = null,
    /** Whether the text of a screen may go to the AI. Null until the user answered. */
    val screenToCloud: Boolean? = null,
    val screenshotsAllowed: Boolean = false,
    /** Used for the weather when the location is off. */
    val city: String? = null,
    val newsFeeds: Set<String> = setOf("ynet", "bbc"),
    val ownFeeds: Set<String> = emptySet(),
    /** The parts of the morning briefing that are on, in the order they are said. */
    val briefing: List<String> = BriefingPart.entries.map { it.name },
    val navigateWithWaze: Boolean = true,
    val lockedReading: LockedReading = LockedReading.OFF,
    /** The notification with buttons for the lock screen. */
    val lockButtons: Boolean = false,
    val quickTimerMinutes: Int = 5,
    /** The actions of the buttons widget. */
    val quickActions: List<String> = listOf("flashlight_toggle", "weather", "briefing", "battery_status"),
    val widgetAnswer: Boolean = true,
    val hearWith: HearWith = HearWith.AUTO,
    val thinkWith: ThinkWith = ThinkWith.AUTO,
    /** Whether large downloads may use mobile data. */
    val modelsOnMobile: Boolean = false,
    /** What Ultron says before he is asked. */
    val alertMeetings: Boolean = true,
    val meetingMinutes: Int = 10,
    val alertBattery: Boolean = true,
    val batteryLevel: Int = 20,
    val alertFlights: Boolean = true,
    val alertsAloud: Boolean = false,
    /** "Remember this" on any screen. */
    val saveScreens: Boolean = true,
    /** "What did I miss in the group?" */
    val groupCatchUp: Boolean = true,
    /** What people call the user in groups, with commas between names. */
    val myName: String = "",
    /** Asking about a picture from the camera. */
    val askPictures: Boolean = true,
    /** Learning tasks by watching, and repeating them. */
    val teachTasks: Boolean = true,
    /** Abilities from a description, one plan for several requests, and the list of what did not work. */
    val general: Boolean = true,
    /** From candle lighting to havdalah Ultron does not start talking. */
    val shabbatMode: Boolean = false,
    /** The user's own words for commands, and the list of what was not understood. */
    val phrases: Boolean = false,
    val habits: Boolean = false,
    val askHow: Boolean = false,
    val growing: Boolean = false,
    val ifThen: Boolean = false,
    val celebrations: Boolean = false,
    val cameraVoice: Boolean = false,
    /** Holds notifications that can wait, and tells about them every [quietEvery] minutes. */
    val smartQuiet: Boolean = false,
    val quietEvery: Int = 120,
    val quietAloud: Boolean = false,
    /** Apps and people that always come through at once. */
    val quietApps: Set<String> = emptySet(),
    val quietPeople: Set<String> = emptySet(),
    /** Short answers to choose from. [replyApps] are names of ChatApp. "*" in [replyPeople] is everyone. */
    val replyIdeas: Boolean = false,
    val replyApps: Set<String> = emptySet(),
    val replyPeople: Set<String> = emptySet(),
    /** "Let's continue yesterday's talk". */
    val pastTalks: Boolean = false,
    /** The look of the core that is used now, as in CoreTheme. */
    val coreLook: String? = null,
    /** The saved looks. */
    val coreLooks: Set<String> = emptySet(),
    val holidayLooks: Boolean = false,
    val phoneHistory: Boolean = false,
    /** Lines of SaidName. */
    val saidNames: Set<String> = emptySet(),
    /** Lines of OwnPersona. */
    val ownPersonas: String = "",
    /** The name of the one that is used now. */
    val ownPersona: String? = null,
    val subtitleSize: Float = 1f,
    val notesToCloud: Boolean = false,
    val followMinutes: Int = 60,
    val whosWho: Boolean = false,
    val relatives: String = "",
    val diary: Boolean = false,
    val diaryToCloud: Boolean = false,
    val countdownsOn: Boolean = false,
    val sources: Boolean = false,
    /** Of the person who uses the phone now. */
    val countdowns: String = "",
    val dailyTip: Boolean = false,
    val levels: Boolean = false,
    val levelScore: String = "",
    val practicesOn: Boolean = false,
    val practices: String = "",
    val ownWake: String = "",
    val interruptSpeaker: Boolean = false,
    val answerLength: AnswerLength = AnswerLength.NORMAL,
    val pictureEvents: Boolean = false,
    val cinema: Boolean = false,
    val fixToCloud: Boolean = false,
    val iconFollows: Boolean = false,
    val personaVoices: Boolean = false,
    /** The screen stays on for at most this long. */
    val awakeMinutes: Int = 30,
    /** The voice of each personality, as [app.ultron.assistant.core.persona.PersonaVoices] writes it. */
    val personaVoiceMap: String = "",
    /** What to say to a caller whose call is declined. Empty for the ready one. */
    val declineWords: String = "",
    val datesOn: Boolean = false,
    val callNames: Boolean = false,
    /** What Ultron calls the user, for each personality, and for each child. See [app.ultron.assistant.core.persona.CallName]. */
    val callName: String = "",
    val personaNames: String = "",
    val keptDates: String = "",
    val kidNames: String = "",
    val giftsToCloud: Boolean = false,
    val laterOn: Boolean = false,
    val snippetsOn: Boolean = false,
    val mirrorWarned: Boolean = false,
    val humanRobot: Boolean = true,
    val expressive: Boolean = true,
    /** How much of a machine is in the voice, from 0 to 1. */
    val robotAmount: Float = 0.4f,
    val usualApps: String = "",
    val snippets: String = "",
    val sleepLearn: Boolean = false,
    val sciFont: Boolean = false,
    val translateIn: Boolean = false,
    val translateAloud: Boolean = false,
    val sleepNights: String = "",
    val sleepAsked: String = "",
    val noteApp: String = "",
    val translateApps: Set<String> = emptySet(),
    val translatePeople: Set<String> = emptySet(),
    val popupLook: Boolean = false,
    val mutesOn: Boolean = false,
    val meetingAlarm: Boolean = false,
    val meetingRule: String = "",
    val meetingMade: String = "",
    val mutedChats: String = "",
    val keepAnswers: Boolean = false,
    val kidStories: Boolean = false,
    val clashWarn: Boolean = false,
    val answerCards: Boolean = false,
    val sendLater: Boolean = false,
    val watchOn: Boolean = false,
    val watchVoice: WatchVoice = WatchVoice.WATCH,
    val bigText: Boolean = false,
    val filesVoice: Boolean = false,
    /** Month and day, such as "03-05". */
    val birthday: String? = null,
    val sounds: Boolean = false, val soundListen: Boolean = true, val soundThink: Boolean = true, val soundDone: Boolean = true, val soundError: Boolean = true,
    val writeLikeMe: Boolean = false,
    val styleToCloud: Boolean = false,
    /** Whether Ultron says who is calling. In driving mode it always does. */
    val callerMode: app.ultron.assistant.core.calls.CallerMode = app.ultron.assistant.core.calls.CallerMode.OFF,
    val callerLocked: Boolean = false,
    val callerNumbers: Boolean = false,
    val driving: Boolean = false,
    /** Presses the switches of the phone's own settings, instead of only opening the page. */
    val settingsByVoice: Boolean = false,
    /** Bluetooth names of the user's cars, and the people whose messages are read aloud while driving. */
    val cars: Set<String> = emptySet(),
    val drivingPeople: Set<String> = emptySet(),
    /** Messages from Ultron to Ultron. Nothing connects before the user adds a friend. */
    val friends: Boolean = true,
    val friendsName: String = "",
    /** Stay connected, so that a message arrives at once. */
    val friendsFast: Boolean = true,
    /** Read aloud also when the phone is locked. */
    val friendsLocked: Boolean = false,
    /** Whether lists, reminders and the calendar are read on a locked phone. */
    val lockedPersonal: Boolean = false,
    /** Calls to contacts while the phone is locked. Each one is asked about first. */
    val lockedCalls: Boolean = false,
    /** Ultron notices meetings, noise and the night, and answers accordingly. */
    val autoModes: Boolean = true,
    /** The names of the modes that are off. With a question mark: the user corrected it once. */
    val modesOff: Set<String> = emptySet(),
    /** Wordings that Gemini understood are done by the phone the next time. See Learned. */
    val learnWords: Boolean = true,
    val learned: String = "",
    /** Links to the user's own apps. */
    val ownApps: Boolean = true,
    /** Trivia, Truth or Dare and 20 Questions. */
    val games: Boolean = true,
    /** New trivia questions from Gemini. */
    val gameAi: Boolean = false,
    /** Buses, trains and trips. */
    val transit: Boolean = true,
    /** Live positions from Open Bus. Off means only the timetable. */
    val transitLive: Boolean = true,
    /** Minutes to be early at the stop. */
    val transitSpare: Int = 3,
    /** See MyBus. */
    val myBus: String = "",
    /** The screen helper. Only the user turns it on, after an explanation. */
    val helperOn: Boolean = false,
    val helperPerHour: Int = 6,
    val helperBudget: Int = 10,
    val helperCloudApps: Set<String> = emptySet(),
    val helperSkipped: Set<String> = emptySet(),
    val extras: ExtraSwitches = ExtraSwitches(),
) {
    val updateNews get() = extras.updateNews
    val helperOff get() = extras.helperOff
    val bootShow get() = extras.bootShow
    val standby get() = extras.standby
    val standbySide get() = extras.standbySide
    val dayPlans get() = extras.dayPlans
    val callControls get() = extras.callControls
    val callWake get() = extras.callWake
    val appSearch get() = extras.appSearch
    val sayNames get() = extras.sayNames
    val subtitles get() = extras.subtitles
    val notebook get() = extras.notebook
    val followReminders get() = extras.followReminders
    val closeApps get() = extras.closeApps
    val corePlay get() = extras.corePlay
    val coreDance get() = extras.coreDance
    val screenRecord get() = extras.screenRecord
    val qrCodes get() = extras.qrCodes
    val saveContacts get() = extras.saveContacts
    val nightLook get() = extras.nightLook
    val nightBySun get() = extras.nightBySun
    val chargeShow get() = extras.chargeShow
    val bluetoothVoice get() = extras.bluetoothVoice
    val autoScroll get() = extras.autoScroll
    val findApps get() = extras.findApps
    val edgeGlow get() = extras.edgeGlow
    val sleepTimer get() = extras.sleepTimer
    val sendPlace get() = extras.sendPlace
    val sideBySide get() = extras.sideBySide
    val coreTilt get() = extras.coreTilt
    val whisperMode get() = extras.whisperMode
    val whisperNights get() = extras.whisperNights
    val silenceMeeting get() = extras.silenceMeeting
    val silenceVibrate get() = extras.silenceVibrate
    val stayAwake get() = extras.stayAwake
    val topicBack get() = extras.topicBack
    val fixWriting get() = extras.fixWriting
    val coreFeelings get() = extras.coreFeelings
    val declineText get() = extras.declineText
    val twoGuesses get() = extras.twoGuesses
    val askHelp get() = extras.askHelp
    val hapticsOn get() = extras.hapticsOn
    val timerRings get() = extras.timerRings
    val shakeTalk get() = extras.shakeTalk
    val flipQuiet get() = extras.flipQuiet
    val gesturesDark get() = extras.gesturesDark
    val boredOn get() = extras.boredOn
    val giftsOn get() = extras.giftsOn
    val hudOn get() = extras.hudOn
    val tonesOn get() = extras.tonesOn
    val trailOn get() = extras.trailOn
    val usualAppOn get() = extras.usualAppOn
    val promisesOn get() = extras.promisesOn
    val stickersOn get() = extras.stickersOn
    val findOnPage get() = extras.findOnPage
    val mirrorOn get() = extras.mirrorOn
    val outsideNotes get() = extras.outsideNotes
    val podcastsOn get() = extras.podcastsOn
    val humOn get() = extras.humOn
    val touchSparks get() = extras.touchSparks
    val dataOn get() = extras.dataOn
    val screenCall get() = extras.screenCall
    val lastDownload get() = extras.lastDownload
    val whoseNumber get() = extras.whoseNumber
    val bigTextDriving get() = extras.bigTextDriving

    fun voice(language: Language) = if (language == Language.HEBREW) hebrewVoice else englishVoice
}

@Singleton
class SettingsStore @Inject constructor(private val store: DataStore<Preferences>, private val profile: CurrentProfile = CurrentProfile()) {
    val settings: Flow<UltronSettings> = combine(store.data, profile.id) { saved, _ -> read(saved) }

    // Voice and language belong to one person. The owner keeps the plain names.
    private fun own(name: String) = profile.id.value.let { if (it == OWNER) name else "${name}_p$it" }
    private fun ownText(key: Preferences.Key<String>) = stringPreferencesKey(own(key.name))
    private fun ownFlag(key: Preferences.Key<Boolean>) = booleanPreferencesKey(own(key.name))
    private fun ownNumber(key: Preferences.Key<Float>) = floatPreferencesKey(own(key.name))

    suspend fun forget(person: Int) { store.edit { saved -> saved.asMap().keys.filter { it.name.endsWith("_p$person") }.forEach { saved.remove(it) } } }

    suspend fun current(): UltronSettings = settings.first()

    suspend fun update(change: (UltronSettings) -> UltronSettings) {
        store.edit { saved ->
            val new = change(read(saved))
            fun put(key: Preferences.Key<String>, value: String?) {
                if (value == null) saved.remove(key) else saved[key] = value
            }
            put(MODEL, new.model)
            put(ownText(HEBREW_VOICE), new.hebrewVoice)
            put(ownText(ENGLISH_VOICE), new.englishVoice)
            saved[ownFlag(SHARE_MEMORIES)] = new.shareMemories
            saved[ownText(SPEECH_LANGUAGE)] = new.speechLanguage.name
            saved[ownText(ANSWER_LANGUAGE)] = new.answerLanguage.name
            saved[SILENCE_2] = new.silenceSeconds
            saved[ownFlag(SPEAK_TYPED)] = new.speakTypedReplies
            saved[ownFlag(INTERRUPT)] = new.interruptByVoice
            saved[ownText(FOLLOW_UP_SECONDS)] = new.followUpSeconds.toString()
            saved[ownText(PERSONALITY)] = new.personality.name
            saved[ownFlag(STRONG_LANGUAGE)] = new.strongLanguage
            saved[LIVING_CORE] = new.livingCore
            saved[ownNumber(RATE)] = new.speechRate
            saved[ownFlag(ROBOTIC)] = new.robotic
            saved[ownNumber(PITCH)] = new.voicePitch
            saved[ownFlag(ECHO)] = new.voiceEcho
            saved[ownFlag(DEEP)] = new.voiceDeep
            saved[FLOATING_CORE] = new.floatingCore
            saved[BOOT_SHOW] = new.bootShow
            saved[WAKE_ON] = new.wakeOn
            saved[WAKE_PHRASES] = new.wakePhrases
            saved[WAKE_SENSITIVITY] = new.wakeSensitivity
            saved[WAKE_SOUND] = new.wakeSound
            saved[WAKE_VIBRATION] = new.wakeVibration
            saved[WAKE_CHARGING] = new.wakeOnlyCharging
            saved[QUIET_FROM] = new.quietFrom
            saved[QUIET_TO] = new.quietTo
            saved[WAKE_BATTERY] = new.wakeMinBattery
            saved[DICTATION_BUTTON] = new.dictationButton
            saved[MUTED_APPS] = new.mutedApps
            if (new.screenToCloud == null) saved -= SCREEN_TO_CLOUD else saved[SCREEN_TO_CLOUD] = new.screenToCloud
            saved[SCREENSHOTS_ALLOWED] = new.screenshotsAllowed
            put(CITY, new.city)
            saved[NEWS_FEEDS] = new.newsFeeds
            saved[OWN_FEEDS] = new.ownFeeds
            saved[BRIEFING] = new.briefing.joinToString(",")
            saved[WAZE] = new.navigateWithWaze
            saved[LOCKED_READING] = new.lockedReading.name
            saved[LOCK_BUTTONS] = new.lockButtons
            saved[QUICK_TIMER] = new.quickTimerMinutes
            saved[QUICK_ACTIONS] = new.quickActions.joinToString(",")
            saved[WIDGET_ANSWER] = new.widgetAnswer
            saved[HEAR_WITH] = new.hearWith.name
            saved[THINK_WITH] = new.thinkWith.name
            saved[MODELS_ON_MOBILE] = new.modelsOnMobile
            saved[ALERT_MEETINGS] = new.alertMeetings
            saved[MEETING_MINUTES] = new.meetingMinutes
            saved[ALERT_BATTERY] = new.alertBattery
            saved[BATTERY_LEVEL] = new.batteryLevel
            saved[ALERT_FLIGHTS] = new.alertFlights
            saved[ALERTS_ALOUD] = new.alertsAloud
            saved[SAVE_SCREENS] = new.saveScreens
            saved[GROUP_CATCH_UP] = new.groupCatchUp
            saved[ownText(MY_NAME)] = new.myName
            saved[ASK_PICTURES] = new.askPictures
            saved[TEACH_TASKS] = new.teachTasks
            saved[GENERAL] = new.general
            saved[SHABBAT] = new.shabbatMode
            saved[PHRASES] = new.phrases
            saved[HABITS] = new.habits
            saved[ASK_HOW] = new.askHow
            saved[GROWING] = new.growing
            saved[IF_THEN] = new.ifThen
            saved[CELEBRATIONS] = new.celebrations
            saved[CAMERA_VOICE] = new.cameraVoice
            saved[SMART_QUIET] = new.smartQuiet
            saved[QUIET_EVERY] = new.quietEvery
            saved[QUIET_ALOUD] = new.quietAloud
            saved[QUIET_APPS] = new.quietApps
            saved[QUIET_PEOPLE] = new.quietPeople
            saved[REPLY_IDEAS] = new.replyIdeas
            saved[REPLY_APPS] = new.replyApps
            saved[REPLY_PEOPLE] = new.replyPeople
            saved[ownFlag(PAST_TALKS)] = new.pastTalks
            put(CORE_LOOK, new.coreLook)
            saved[CORE_LOOKS] = new.coreLooks
            saved[HOLIDAY_LOOKS] = new.holidayLooks
            saved[STANDBY] = new.standby
            saved[STANDBY_SIDE] = new.standbySide
            saved[DAY_PLANS] = new.dayPlans
            saved[PHONE_HISTORY] = new.phoneHistory
            saved[CALL_CONTROLS] = new.callControls
            saved[CALL_WAKE] = new.callWake
            saved[APP_SEARCH] = new.appSearch
            saved[SAY_NAMES] = new.sayNames
            saved[SAID_NAMES] = new.saidNames
            saved[ownText(OWN_PERSONAS)] = new.ownPersonas
            put(ownText(OWN_PERSONA), new.ownPersona)
            saved[SUBTITLES] = new.subtitles
            saved[SUBTITLE_SIZE] = new.subtitleSize
            saved[NOTEBOOK] = new.notebook
            saved[NOTES_TO_CLOUD] = new.notesToCloud
            saved[FOLLOW_REMINDERS] = new.followReminders
            saved[FOLLOW_MINUTES] = new.followMinutes
            saved[WHOS_WHO] = new.whosWho
            saved[ownText(RELATIVES)] = new.relatives
            saved[DIARY] = new.diary
            saved[DIARY_TO_CLOUD] = new.diaryToCloud
            saved[CLOSE_APPS] = new.closeApps
            saved[CORE_PLAY] = new.corePlay
            saved[CORE_DANCE] = new.coreDance
            saved[SCREEN_RECORD] = new.screenRecord
            saved[COUNTDOWNS_ON] = new.countdownsOn
            saved[SOURCES] = new.sources
            saved[QR_CODES] = new.qrCodes
            saved[SAVE_CONTACTS] = new.saveContacts
            saved[ownText(COUNTDOWNS)] = new.countdowns
            saved[DAILY_TIP] = new.dailyTip
            saved[LEVELS] = new.levels
            saved[NIGHT_LOOK] = new.nightLook
            saved[NIGHT_BY_SUN] = new.nightBySun
            saved[CHARGE_SHOW] = new.chargeShow
            saved[ownText(LEVEL_SCORE)] = new.levelScore
            saved[PRACTICES_ON] = new.practicesOn
            saved[BLUETOOTH_VOICE] = new.bluetoothVoice
            saved[AUTO_SCROLL] = new.autoScroll
            saved[FIND_APPS] = new.findApps
            saved[ownText(PRACTICES)] = new.practices
            saved[EDGE_GLOW] = new.edgeGlow
            saved[ownText(OWN_WAKE)] = new.ownWake
            saved[INTERRUPT_SPEAKER] = new.interruptSpeaker
            saved[SLEEP_TIMER] = new.sleepTimer
            saved[SEND_PLACE] = new.sendPlace
            saved[SIDE_BY_SIDE] = new.sideBySide
            saved[ownText(ANSWER_LENGTH)] = new.answerLength.name
            saved[PICTURE_EVENTS] = new.pictureEvents
            saved[CORE_TILT] = new.coreTilt
            saved[CINEMA] = new.cinema
            saved[WHISPER_MODE] = new.whisperMode
            saved[WHISPER_NIGHTS] = new.whisperNights
            saved[SILENCE_MEETING] = new.silenceMeeting
            saved[SILENCE_VIBRATE] = new.silenceVibrate
            saved[STAY_AWAKE] = new.stayAwake
            saved[TOPIC_BACK] = new.topicBack
            saved[FIX_WRITING] = new.fixWriting
            saved[FIX_TO_CLOUD] = new.fixToCloud
            saved[ICON_FOLLOWS] = new.iconFollows
            saved[CORE_FEELINGS] = new.coreFeelings
            saved[PERSONA_VOICES] = new.personaVoices
            saved[DECLINE_TEXT] = new.declineText
            saved[AWAKE_MINUTES] = new.awakeMinutes.toString()
            saved[ownText(PERSONA_VOICES_MAP)] = new.personaVoiceMap
            saved[ownText(DECLINE_WORDS)] = new.declineWords
            saved[TWO_GUESSES] = new.twoGuesses
            saved[ASK_HELP] = new.askHelp
            saved[DATES_ON] = new.datesOn
            saved[HAPTICS_ON] = new.hapticsOn
            saved[TIMER_RINGS] = new.timerRings
            saved[CALL_NAMES] = new.callNames
            saved[SHAKE_TALK] = new.shakeTalk
            saved[FLIP_QUIET] = new.flipQuiet
            saved[GESTURES_DARK] = new.gesturesDark
            saved[KID_NAMES] = new.kidNames
            saved[ownText(CALL_NAME)] = new.callName
            saved[ownText(PERSONA_NAMES)] = new.personaNames
            saved[ownText(KEPT_DATES)] = new.keptDates
            saved[BORED_ON] = new.boredOn
            saved[GIFTS_ON] = new.giftsOn
            saved[GIFTS_TO_CLOUD] = new.giftsToCloud
            saved[HUD_ON] = new.hudOn
            saved[LATER_ON] = new.laterOn
            saved[TONES_ON] = new.tonesOn
            saved[TRAIL_ON] = new.trailOn
            saved[USUAL_APP_ON] = new.usualAppOn
            saved[PROMISES_ON] = new.promisesOn
            saved[STICKERS_ON] = new.stickersOn
            saved[SNIPPETS_ON] = new.snippetsOn
            saved[FIND_ON_PAGE] = new.findOnPage
            saved[MIRROR_ON] = new.mirrorOn
            saved[MIRROR_WARNED] = new.mirrorWarned
            saved[HUMAN_ROBOT] = new.humanRobot
            saved[EXPRESSIVE] = new.expressive
            saved[ROBOT_AMOUNT] = new.robotAmount
            saved[ownText(USUAL_APPS)] = new.usualApps
            saved[ownText(SNIPPETS)] = new.snippets
            saved[OUTSIDE_NOTES] = new.outsideNotes
            saved[PODCASTS_ON] = new.podcastsOn
            saved[SLEEP_LEARN] = new.sleepLearn
            saved[HUM_ON] = new.humOn
            saved[SCI_FONT] = new.sciFont
            saved[TOUCH_SPARKS] = new.touchSparks
            saved[DATA_ON] = new.dataOn
            saved[TRANSLATE_IN] = new.translateIn
            saved[TRANSLATE_ALOUD] = new.translateAloud
            saved[NOTE_APP] = new.noteApp
            saved[TRANSLATE_APPS] = new.translateApps
            saved[TRANSLATE_PEOPLE] = new.translatePeople
            saved[ownText(SLEEP_NIGHTS)] = new.sleepNights
            saved[ownText(SLEEP_ASKED)] = new.sleepAsked
            saved[POPUP_LOOK] = new.popupLook
            saved[SCREEN_CALL] = new.screenCall
            saved[MUTES_ON] = new.mutesOn
            saved[MEETING_ALARM] = new.meetingAlarm
            saved[MUTED_CHATS] = new.mutedChats
            saved[ownText(MEETING_RULE)] = new.meetingRule
            saved[ownText(MEETING_MADE)] = new.meetingMade
            saved[KEEP_ANSWERS] = new.keepAnswers
            saved[KID_STORIES] = new.kidStories
            saved[CLASH_WARN] = new.clashWarn
            saved[ANSWER_CARDS] = new.answerCards
            saved[SEND_LATER] = new.sendLater
            saved[LAST_DOWNLOAD] = new.lastDownload
            saved[WHOSE_NUMBER] = new.whoseNumber
            saved[WATCH_ON] = new.watchOn
            saved[WATCH_VOICE] = new.watchVoice.name
            saved[BIG_TEXT] = new.bigText
            saved[BIG_TEXT_DRIVING] = new.bigTextDriving
            saved[FILES_VOICE] = new.filesVoice
            put(ownText(BIRTHDAY), new.birthday)
            saved[SOUNDS] = new.sounds
            saved[SOUND_LISTEN] = new.soundListen
            saved[SOUND_THINK] = new.soundThink
            saved[SOUND_DONE] = new.soundDone
            saved[SOUND_ERROR] = new.soundError
            saved[ownFlag(WRITE_LIKE_ME)] = new.writeLikeMe
            saved[ownFlag(STYLE_CLOUD)] = new.styleToCloud
            saved[CALLER] = new.callerMode.name
            saved[CALLER_LOCKED] = new.callerLocked
            saved[CALLER_NUMBERS] = new.callerNumbers
            saved[DRIVING] = new.driving
            saved[SETTINGS_VOICE] = new.settingsByVoice
            saved[CARS] = new.cars
            saved[DRIVING_PEOPLE] = new.drivingPeople
            saved[FRIENDS] = new.friends
            saved[FRIENDS_NAME] = new.friendsName
            saved[FRIENDS_FAST] = new.friendsFast
            saved[FRIENDS_LOCKED] = new.friendsLocked
            saved[LOCKED_PERSONAL] = new.lockedPersonal
            saved[LOCKED_CALLS] = new.lockedCalls
            saved[AUTO_MODES] = new.autoModes
            saved[MODES_OFF] = new.modesOff
            saved[ownFlag(LEARN_WORDS)] = new.learnWords
            saved[ownText(LEARNED)] = new.learned
            saved[OWN_APPS] = new.ownApps
            saved[GAMES] = new.games
            saved[GAME_AI] = new.gameAi
            saved[TRANSIT] = new.transit
            saved[TRANSIT_LIVE] = new.transitLive
            saved[TRANSIT_SPARE] = new.transitSpare
            saved[MY_BUS] = new.myBus
            saved[UPDATE_NEWS] = new.updateNews
            saved[HELPER_ON] = new.helperOn
            saved[HELPER_PER_HOUR] = new.helperPerHour
            saved[HELPER_BUDGET] = new.helperBudget
            saved[HELPER_CLOUD_APPS] = new.helperCloudApps
            saved[HELPER_SKIPPED] = new.helperSkipped
            saved[HELPER_OFF] = new.helperOff
            if (new.alertsToCloud == null) saved -= ALERTS_TO_CLOUD else saved[ALERTS_TO_CLOUD] = new.alertsToCloud
        }
    }

    private fun read(saved: Preferences): UltronSettings {
        val defaults = UltronSettings()
        return UltronSettings(
            extras = ExtraSwitches(
                updateNews = saved[UPDATE_NEWS] ?: defaults.updateNews,
                helperOff = saved[HELPER_OFF] ?: defaults.helperOff,
                bootShow = saved[BOOT_SHOW] ?: defaults.bootShow,
                standby = saved[STANDBY] ?: defaults.standby,
                standbySide = saved[STANDBY_SIDE] ?: defaults.standbySide,
                dayPlans = saved[DAY_PLANS] ?: defaults.dayPlans,
                callControls = saved[CALL_CONTROLS] ?: defaults.callControls,
                callWake = saved[CALL_WAKE] ?: defaults.callWake,
                appSearch = saved[APP_SEARCH] ?: defaults.appSearch,
                sayNames = saved[SAY_NAMES] ?: defaults.sayNames,
                subtitles = saved[SUBTITLES] ?: defaults.subtitles,
                notebook = saved[NOTEBOOK] ?: defaults.notebook,
                followReminders = saved[FOLLOW_REMINDERS] ?: defaults.followReminders,
                closeApps = saved[CLOSE_APPS] ?: defaults.closeApps,
                corePlay = saved[CORE_PLAY] ?: defaults.corePlay,
                coreDance = saved[CORE_DANCE] ?: defaults.coreDance,
                screenRecord = saved[SCREEN_RECORD] ?: defaults.screenRecord,
                qrCodes = saved[QR_CODES] ?: defaults.qrCodes,
                saveContacts = saved[SAVE_CONTACTS] ?: defaults.saveContacts,
                nightLook = saved[NIGHT_LOOK] ?: defaults.nightLook,
                nightBySun = saved[NIGHT_BY_SUN] ?: defaults.nightBySun,
                chargeShow = saved[CHARGE_SHOW] ?: defaults.chargeShow,
                bluetoothVoice = saved[BLUETOOTH_VOICE] ?: defaults.bluetoothVoice,
                autoScroll = saved[AUTO_SCROLL] ?: defaults.autoScroll,
                findApps = saved[FIND_APPS] ?: defaults.findApps,
                edgeGlow = saved[EDGE_GLOW] ?: defaults.edgeGlow,
                sleepTimer = saved[SLEEP_TIMER] ?: defaults.sleepTimer,
                sendPlace = saved[SEND_PLACE] ?: defaults.sendPlace,
                sideBySide = saved[SIDE_BY_SIDE] ?: defaults.sideBySide,
                coreTilt = saved[CORE_TILT] ?: defaults.coreTilt,
                whisperMode = saved[WHISPER_MODE] ?: defaults.whisperMode,
                whisperNights = saved[WHISPER_NIGHTS] ?: defaults.whisperNights,
                silenceMeeting = saved[SILENCE_MEETING] ?: defaults.silenceMeeting,
                silenceVibrate = saved[SILENCE_VIBRATE] ?: defaults.silenceVibrate,
                stayAwake = saved[STAY_AWAKE] ?: defaults.stayAwake,
                topicBack = saved[TOPIC_BACK] ?: defaults.topicBack,
                fixWriting = saved[FIX_WRITING] ?: defaults.fixWriting,
                coreFeelings = saved[CORE_FEELINGS] ?: defaults.coreFeelings,
                declineText = saved[DECLINE_TEXT] ?: defaults.declineText,
                twoGuesses = saved[TWO_GUESSES] ?: defaults.twoGuesses,
                askHelp = saved[ASK_HELP] ?: defaults.askHelp,
                hapticsOn = saved[HAPTICS_ON] ?: defaults.hapticsOn,
                timerRings = saved[TIMER_RINGS] ?: defaults.timerRings,
                shakeTalk = saved[SHAKE_TALK] ?: defaults.shakeTalk,
                flipQuiet = saved[FLIP_QUIET] ?: defaults.flipQuiet,
                gesturesDark = saved[GESTURES_DARK] ?: defaults.gesturesDark,
                boredOn = saved[BORED_ON] ?: defaults.boredOn,
                giftsOn = saved[GIFTS_ON] ?: defaults.giftsOn,
                hudOn = saved[HUD_ON] ?: defaults.hudOn,
                tonesOn = saved[TONES_ON] ?: defaults.tonesOn,
                trailOn = saved[TRAIL_ON] ?: defaults.trailOn,
                usualAppOn = saved[USUAL_APP_ON] ?: defaults.usualAppOn,
                promisesOn = saved[PROMISES_ON] ?: defaults.promisesOn,
                stickersOn = saved[STICKERS_ON] ?: defaults.stickersOn,
                findOnPage = saved[FIND_ON_PAGE] ?: defaults.findOnPage,
                mirrorOn = saved[MIRROR_ON] ?: defaults.mirrorOn,
                outsideNotes = saved[OUTSIDE_NOTES] ?: defaults.outsideNotes,
                podcastsOn = saved[PODCASTS_ON] ?: defaults.podcastsOn,
                humOn = saved[HUM_ON] ?: defaults.humOn,
                touchSparks = saved[TOUCH_SPARKS] ?: defaults.touchSparks,
                dataOn = saved[DATA_ON] ?: defaults.dataOn,
                screenCall = saved[SCREEN_CALL] ?: defaults.screenCall,
                lastDownload = saved[LAST_DOWNLOAD] ?: defaults.lastDownload,
                whoseNumber = saved[WHOSE_NUMBER] ?: defaults.whoseNumber,
                bigTextDriving = saved[BIG_TEXT_DRIVING] ?: defaults.bigTextDriving,
            ),
            model = saved[MODEL],
            shareMemories = saved[ownFlag(SHARE_MEMORIES)] ?: defaults.shareMemories,
            speechLanguage = SpeechLanguage.entries.find { it.name == saved[ownText(SPEECH_LANGUAGE)] } ?: defaults.speechLanguage,
            answerLanguage = SpeechLanguage.entries.find { it.name == saved[ownText(ANSWER_LANGUAGE)] } ?: defaults.answerLanguage,
            silenceSeconds = saved[SILENCE_2] ?: saved[SILENCE]?.takeIf { it != 3 } ?: defaults.silenceSeconds,
            speakTypedReplies = saved[ownFlag(SPEAK_TYPED)] ?: defaults.speakTypedReplies,
            interruptByVoice = saved[ownFlag(INTERRUPT)] ?: defaults.interruptByVoice,
            followUpSeconds = saved[ownText(FOLLOW_UP_SECONDS)]?.toIntOrNull() ?: defaults.followUpSeconds,
            personality = Personality.entries.find { it.name == saved[ownText(PERSONALITY)] } ?: defaults.personality,
            strongLanguage = saved[ownFlag(STRONG_LANGUAGE)] ?: defaults.strongLanguage,
            livingCore = saved[LIVING_CORE] ?: defaults.livingCore,
            speechRate = saved[ownNumber(RATE)] ?: defaults.speechRate,
            robotic = saved[ownFlag(ROBOTIC)] ?: defaults.robotic,
            voicePitch = saved[ownNumber(PITCH)] ?: defaults.voicePitch,
            voiceEcho = saved[ownFlag(ECHO)] ?: defaults.voiceEcho,
            voiceDeep = saved[ownFlag(DEEP)] ?: defaults.voiceDeep,
            floatingCore = saved[FLOATING_CORE] ?: defaults.floatingCore,
            hebrewVoice = saved[ownText(HEBREW_VOICE)],
            englishVoice = saved[ownText(ENGLISH_VOICE)],
            wakeOn = saved[WAKE_ON] ?: defaults.wakeOn,
            wakePhrases = saved[WAKE_PHRASES] ?: defaults.wakePhrases,
            wakeSensitivity = saved[WAKE_SENSITIVITY] ?: defaults.wakeSensitivity,
            wakeSound = saved[WAKE_SOUND] ?: defaults.wakeSound,
            wakeVibration = saved[WAKE_VIBRATION] ?: defaults.wakeVibration,
            wakeOnlyCharging = saved[WAKE_CHARGING] ?: defaults.wakeOnlyCharging,
            quietFrom = saved[QUIET_FROM] ?: defaults.quietFrom,
            quietTo = saved[QUIET_TO] ?: defaults.quietTo,
            wakeMinBattery = saved[WAKE_BATTERY] ?: defaults.wakeMinBattery,
            dictationButton = saved[DICTATION_BUTTON] ?: defaults.dictationButton,
            mutedApps = saved[MUTED_APPS] ?: defaults.mutedApps,
            alertsToCloud = saved[ALERTS_TO_CLOUD],
            screenToCloud = saved[SCREEN_TO_CLOUD],
            screenshotsAllowed = saved[SCREENSHOTS_ALLOWED] ?: defaults.screenshotsAllowed,
            city = saved[CITY],
            newsFeeds = saved[NEWS_FEEDS] ?: defaults.newsFeeds,
            ownFeeds = saved[OWN_FEEDS] ?: defaults.ownFeeds,
            briefing = saved[BRIEFING]?.split(',')?.filter { name -> BriefingPart.entries.any { it.name == name } } ?: defaults.briefing,
            navigateWithWaze = saved[WAZE] ?: defaults.navigateWithWaze,
            lockedReading = LockedReading.entries.find { it.name == saved[LOCKED_READING] } ?: defaults.lockedReading,
            lockButtons = saved[LOCK_BUTTONS] ?: defaults.lockButtons,
            quickTimerMinutes = saved[QUICK_TIMER] ?: defaults.quickTimerMinutes,
            quickActions = saved[QUICK_ACTIONS]?.split(',') ?: defaults.quickActions,
            widgetAnswer = saved[WIDGET_ANSWER] ?: defaults.widgetAnswer,
            hearWith = HearWith.entries.find { it.name == saved[HEAR_WITH] } ?: defaults.hearWith,
            thinkWith = ThinkWith.entries.find { it.name == saved[THINK_WITH] } ?: defaults.thinkWith,
            modelsOnMobile = saved[MODELS_ON_MOBILE] ?: defaults.modelsOnMobile,
            alertMeetings = saved[ALERT_MEETINGS] ?: defaults.alertMeetings,
            meetingMinutes = saved[MEETING_MINUTES] ?: defaults.meetingMinutes,
            alertBattery = saved[ALERT_BATTERY] ?: defaults.alertBattery,
            batteryLevel = saved[BATTERY_LEVEL] ?: defaults.batteryLevel,
            alertFlights = saved[ALERT_FLIGHTS] ?: defaults.alertFlights,
            alertsAloud = saved[ALERTS_ALOUD] ?: defaults.alertsAloud,
            saveScreens = saved[SAVE_SCREENS] ?: defaults.saveScreens,
            groupCatchUp = saved[GROUP_CATCH_UP] ?: defaults.groupCatchUp,
            myName = saved[ownText(MY_NAME)] ?: defaults.myName,
            askPictures = saved[ASK_PICTURES] ?: defaults.askPictures,
            teachTasks = saved[TEACH_TASKS] ?: defaults.teachTasks,
            general = saved[GENERAL] ?: defaults.general,
            shabbatMode = saved[SHABBAT] ?: defaults.shabbatMode,
            phrases = saved[PHRASES] ?: defaults.phrases,
            habits = saved[HABITS] ?: defaults.habits,
            askHow = saved[ASK_HOW] ?: defaults.askHow,
            growing = saved[GROWING] ?: defaults.growing,
            writeLikeMe = saved[ownFlag(WRITE_LIKE_ME)] ?: defaults.writeLikeMe,
            styleToCloud = saved[ownFlag(STYLE_CLOUD)] ?: defaults.styleToCloud,
            cameraVoice = saved[CAMERA_VOICE] ?: defaults.cameraVoice,
            smartQuiet = saved[SMART_QUIET] ?: defaults.smartQuiet,
            quietEvery = saved[QUIET_EVERY] ?: defaults.quietEvery,
            quietAloud = saved[QUIET_ALOUD] ?: defaults.quietAloud,
            quietApps = saved[QUIET_APPS] ?: defaults.quietApps,
            quietPeople = saved[QUIET_PEOPLE] ?: defaults.quietPeople,
            replyIdeas = saved[REPLY_IDEAS] ?: defaults.replyIdeas,
            replyApps = saved[REPLY_APPS] ?: defaults.replyApps,
            replyPeople = saved[REPLY_PEOPLE] ?: defaults.replyPeople,
            pastTalks = saved[ownFlag(PAST_TALKS)] ?: defaults.pastTalks,
            coreLook = saved[CORE_LOOK],
            coreLooks = saved[CORE_LOOKS] ?: defaults.coreLooks,
            holidayLooks = saved[HOLIDAY_LOOKS] ?: defaults.holidayLooks,
            phoneHistory = saved[PHONE_HISTORY] ?: defaults.phoneHistory,
            saidNames = saved[SAID_NAMES] ?: defaults.saidNames,
            ownPersonas = saved[ownText(OWN_PERSONAS)] ?: defaults.ownPersonas,
            ownPersona = saved[ownText(OWN_PERSONA)],
            subtitleSize = saved[SUBTITLE_SIZE] ?: defaults.subtitleSize,
            notesToCloud = saved[NOTES_TO_CLOUD] ?: defaults.notesToCloud,
            followMinutes = saved[FOLLOW_MINUTES] ?: defaults.followMinutes,
            whosWho = saved[WHOS_WHO] ?: defaults.whosWho,
            relatives = saved[ownText(RELATIVES)] ?: defaults.relatives,
            diary = saved[DIARY] ?: defaults.diary,
            diaryToCloud = saved[DIARY_TO_CLOUD] ?: defaults.diaryToCloud,
            countdownsOn = saved[COUNTDOWNS_ON] ?: defaults.countdownsOn,
            sources = saved[SOURCES] ?: defaults.sources,
            countdowns = saved[ownText(COUNTDOWNS)] ?: defaults.countdowns,
            dailyTip = saved[DAILY_TIP] ?: defaults.dailyTip,
            levels = saved[LEVELS] ?: defaults.levels,
            levelScore = saved[ownText(LEVEL_SCORE)] ?: defaults.levelScore,
            practicesOn = saved[PRACTICES_ON] ?: defaults.practicesOn,
            practices = saved[ownText(PRACTICES)] ?: defaults.practices,
            ownWake = saved[ownText(OWN_WAKE)] ?: defaults.ownWake,
            interruptSpeaker = saved[INTERRUPT_SPEAKER] ?: defaults.interruptSpeaker,
            answerLength = AnswerLength.entries.find { it.name == saved[ownText(ANSWER_LENGTH)] } ?: defaults.answerLength,
            pictureEvents = saved[PICTURE_EVENTS] ?: defaults.pictureEvents,
            cinema = saved[CINEMA] ?: defaults.cinema,
            fixToCloud = saved[FIX_TO_CLOUD] ?: defaults.fixToCloud,
            iconFollows = saved[ICON_FOLLOWS] ?: defaults.iconFollows,
            personaVoices = saved[PERSONA_VOICES] ?: defaults.personaVoices,
            awakeMinutes = saved[AWAKE_MINUTES]?.toIntOrNull()?.coerceIn(1, 180) ?: defaults.awakeMinutes,
            personaVoiceMap = saved[ownText(PERSONA_VOICES_MAP)] ?: defaults.personaVoiceMap,
            declineWords = saved[ownText(DECLINE_WORDS)] ?: defaults.declineWords,
            datesOn = saved[DATES_ON] ?: defaults.datesOn,
            callNames = saved[CALL_NAMES] ?: defaults.callNames,
            kidNames = saved[KID_NAMES] ?: defaults.kidNames,
            callName = saved[ownText(CALL_NAME)] ?: defaults.callName,
            personaNames = saved[ownText(PERSONA_NAMES)] ?: defaults.personaNames,
            keptDates = saved[ownText(KEPT_DATES)] ?: defaults.keptDates,
            giftsToCloud = saved[GIFTS_TO_CLOUD] ?: defaults.giftsToCloud,
            laterOn = saved[LATER_ON] ?: defaults.laterOn,
            snippetsOn = saved[SNIPPETS_ON] ?: defaults.snippetsOn,
            mirrorWarned = saved[MIRROR_WARNED] ?: defaults.mirrorWarned,
            humanRobot = saved[HUMAN_ROBOT] ?: defaults.humanRobot,
            expressive = saved[EXPRESSIVE] ?: defaults.expressive,
            robotAmount = saved[ROBOT_AMOUNT]?.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: defaults.robotAmount,
            usualApps = saved[ownText(USUAL_APPS)] ?: defaults.usualApps,
            snippets = saved[ownText(SNIPPETS)] ?: defaults.snippets,
            sleepLearn = saved[SLEEP_LEARN] ?: defaults.sleepLearn,
            sciFont = saved[SCI_FONT] ?: defaults.sciFont,
            translateIn = saved[TRANSLATE_IN] ?: defaults.translateIn,
            translateAloud = saved[TRANSLATE_ALOUD] ?: defaults.translateAloud,
            noteApp = saved[NOTE_APP] ?: defaults.noteApp,
            translateApps = saved[TRANSLATE_APPS] ?: defaults.translateApps,
            translatePeople = saved[TRANSLATE_PEOPLE] ?: defaults.translatePeople,
            sleepNights = saved[ownText(SLEEP_NIGHTS)] ?: defaults.sleepNights,
            sleepAsked = saved[ownText(SLEEP_ASKED)] ?: defaults.sleepAsked,
            popupLook = saved[POPUP_LOOK] ?: defaults.popupLook,
            mutesOn = saved[MUTES_ON] ?: defaults.mutesOn,
            meetingAlarm = saved[MEETING_ALARM] ?: defaults.meetingAlarm,
            mutedChats = saved[MUTED_CHATS] ?: defaults.mutedChats,
            meetingRule = saved[ownText(MEETING_RULE)] ?: defaults.meetingRule,
            meetingMade = saved[ownText(MEETING_MADE)] ?: defaults.meetingMade,
            keepAnswers = saved[KEEP_ANSWERS] ?: defaults.keepAnswers,
            kidStories = saved[KID_STORIES] ?: defaults.kidStories,
            clashWarn = saved[CLASH_WARN] ?: defaults.clashWarn,
            answerCards = saved[ANSWER_CARDS] ?: defaults.answerCards,
            sendLater = saved[SEND_LATER] ?: defaults.sendLater,
            watchOn = saved[WATCH_ON] ?: defaults.watchOn,
            watchVoice = WatchVoice.entries.find { it.name == saved[WATCH_VOICE] } ?: defaults.watchVoice,
            bigText = saved[BIG_TEXT] ?: defaults.bigText,
            filesVoice = saved[FILES_VOICE] ?: defaults.filesVoice,
            celebrations = saved[CELEBRATIONS] ?: defaults.celebrations,
            birthday = saved[ownText(BIRTHDAY)],
            sounds = saved[SOUNDS] ?: defaults.sounds,
            soundListen = saved[SOUND_LISTEN] ?: defaults.soundListen,
            soundThink = saved[SOUND_THINK] ?: defaults.soundThink,
            soundDone = saved[SOUND_DONE] ?: defaults.soundDone,
            soundError = saved[SOUND_ERROR] ?: defaults.soundError,
            ifThen = saved[IF_THEN] ?: defaults.ifThen,
            callerMode = app.ultron.assistant.core.calls.CallerMode.entries.find { it.name == saved[CALLER] } ?: defaults.callerMode,
            callerLocked = saved[CALLER_LOCKED] ?: defaults.callerLocked,
            callerNumbers = saved[CALLER_NUMBERS] ?: defaults.callerNumbers,
            driving = saved[DRIVING] ?: defaults.driving,
            settingsByVoice = saved[SETTINGS_VOICE] ?: defaults.settingsByVoice,
            cars = saved[CARS] ?: defaults.cars,
            drivingPeople = saved[DRIVING_PEOPLE] ?: defaults.drivingPeople,
            friends = saved[FRIENDS] ?: defaults.friends,
            friendsName = saved[FRIENDS_NAME] ?: defaults.friendsName,
            friendsFast = saved[FRIENDS_FAST] ?: defaults.friendsFast,
            friendsLocked = saved[FRIENDS_LOCKED] ?: defaults.friendsLocked,
            lockedPersonal = saved[LOCKED_PERSONAL] ?: defaults.lockedPersonal,
            lockedCalls = saved[LOCKED_CALLS] ?: defaults.lockedCalls,
            autoModes = saved[AUTO_MODES] ?: defaults.autoModes,
            modesOff = saved[MODES_OFF] ?: defaults.modesOff,
            learnWords = saved[ownFlag(LEARN_WORDS)] ?: defaults.learnWords,
            learned = saved[ownText(LEARNED)] ?: defaults.learned,
            ownApps = saved[OWN_APPS] ?: defaults.ownApps,
            games = saved[GAMES] ?: defaults.games,
            gameAi = saved[GAME_AI] ?: defaults.gameAi,
            transit = saved[TRANSIT] ?: defaults.transit,
            transitLive = saved[TRANSIT_LIVE] ?: defaults.transitLive,
            transitSpare = saved[TRANSIT_SPARE] ?: defaults.transitSpare,
            myBus = saved[MY_BUS] ?: defaults.myBus,
            helperOn = saved[HELPER_ON] ?: defaults.helperOn,
            helperPerHour = saved[HELPER_PER_HOUR] ?: defaults.helperPerHour,
            helperBudget = saved[HELPER_BUDGET] ?: defaults.helperBudget,
            helperCloudApps = saved[HELPER_CLOUD_APPS] ?: defaults.helperCloudApps,
            helperSkipped = saved[HELPER_SKIPPED] ?: defaults.helperSkipped,
        )
    }

    private companion object {
        val ALERT_MEETINGS = booleanPreferencesKey("alert_meetings")
        val MEETING_MINUTES = intPreferencesKey("meeting_minutes")
        val ALERT_BATTERY = booleanPreferencesKey("alert_battery")
        val BATTERY_LEVEL = intPreferencesKey("battery_level")
        val ALERT_FLIGHTS = booleanPreferencesKey("alert_flights")
        val ALERTS_ALOUD = booleanPreferencesKey("alerts_aloud")
        val SAVE_SCREENS = booleanPreferencesKey("save_screens")
        val GROUP_CATCH_UP = booleanPreferencesKey("group_catch_up")
        val MY_NAME = stringPreferencesKey("my_name")
        val UPDATE_NEWS = booleanPreferencesKey("update_news")
        val HELPER_ON = booleanPreferencesKey("helper_on")
        val HELPER_PER_HOUR = intPreferencesKey("helper_per_hour")
        val HELPER_BUDGET = intPreferencesKey("helper_budget")
        val HELPER_CLOUD_APPS = stringSetPreferencesKey("helper_cloud_apps")
        val HELPER_SKIPPED = stringSetPreferencesKey("helper_skipped")
        val HELPER_OFF = stringSetPreferencesKey("helper_off")
        val ASK_PICTURES = booleanPreferencesKey("ask_pictures")
        val TEACH_TASKS = booleanPreferencesKey("teach_tasks")
        val GENERAL = booleanPreferencesKey("general")
        val SHABBAT = booleanPreferencesKey("shabbat_mode")
        val HABITS = booleanPreferencesKey("habits")
        val WRITE_LIKE_ME = booleanPreferencesKey("write_like_me")
        val STYLE_CLOUD = booleanPreferencesKey("style_to_cloud")
        val CAMERA_VOICE = booleanPreferencesKey("camera_voice")
        val SMART_QUIET = booleanPreferencesKey("smart_quiet")
        val QUIET_EVERY = intPreferencesKey("quiet_every")
        val QUIET_ALOUD = booleanPreferencesKey("quiet_aloud")
        val QUIET_APPS = stringSetPreferencesKey("quiet_apps")
        val QUIET_PEOPLE = stringSetPreferencesKey("quiet_people")
        val REPLY_IDEAS = booleanPreferencesKey("reply_ideas")
        val REPLY_APPS = stringSetPreferencesKey("reply_apps")
        val REPLY_PEOPLE = stringSetPreferencesKey("reply_people")
        val PAST_TALKS = booleanPreferencesKey("past_talks")
        val CORE_LOOK = stringPreferencesKey("core_look")
        val CORE_LOOKS = stringSetPreferencesKey("core_looks")
        val HOLIDAY_LOOKS = booleanPreferencesKey("holiday_looks")
        val STANDBY = booleanPreferencesKey("standby")
        val STANDBY_SIDE = booleanPreferencesKey("standby_side")
        val DAY_PLANS = booleanPreferencesKey("day_plans")
        val PHONE_HISTORY = booleanPreferencesKey("phone_history")
        val CALL_CONTROLS = booleanPreferencesKey("call_controls")
        val CALL_WAKE = booleanPreferencesKey("call_wake")
        val APP_SEARCH = booleanPreferencesKey("app_search")
        val SAY_NAMES = booleanPreferencesKey("say_names")
        val SAID_NAMES = stringSetPreferencesKey("said_names")
        val OWN_PERSONAS = stringPreferencesKey("own_personas")
        val OWN_PERSONA = stringPreferencesKey("own_persona")
        val SUBTITLES = booleanPreferencesKey("subtitles")
        val SUBTITLE_SIZE = floatPreferencesKey("subtitle_size")
        val NOTEBOOK = booleanPreferencesKey("notebook")
        val NOTES_TO_CLOUD = booleanPreferencesKey("notes_to_cloud")
        val FOLLOW_REMINDERS = booleanPreferencesKey("follow_reminders")
        val FOLLOW_MINUTES = intPreferencesKey("follow_minutes")
        val WHOS_WHO = booleanPreferencesKey("whos_who")
        val RELATIVES = stringPreferencesKey("relatives")
        val DIARY = booleanPreferencesKey("diary")
        val DIARY_TO_CLOUD = booleanPreferencesKey("diary_to_cloud")
        val CLOSE_APPS = booleanPreferencesKey("close_apps")
        val CORE_PLAY = booleanPreferencesKey("core_play")
        val CORE_DANCE = booleanPreferencesKey("core_dance")
        val SCREEN_RECORD = booleanPreferencesKey("screen_record")
        val COUNTDOWNS_ON = booleanPreferencesKey("countdowns_on")
        val SOURCES = booleanPreferencesKey("sources")
        val QR_CODES = booleanPreferencesKey("qr_codes")
        val SAVE_CONTACTS = booleanPreferencesKey("save_contacts")
        val COUNTDOWNS = stringPreferencesKey("countdowns")
        val DAILY_TIP = booleanPreferencesKey("daily_tip")
        val LEVELS = booleanPreferencesKey("levels")
        val NIGHT_LOOK = booleanPreferencesKey("night_look")
        val NIGHT_BY_SUN = booleanPreferencesKey("night_by_sun")
        val CHARGE_SHOW = booleanPreferencesKey("charge_show")
        val LEVEL_SCORE = stringPreferencesKey("level_score")
        val PRACTICES_ON = booleanPreferencesKey("practices_on")
        val BLUETOOTH_VOICE = booleanPreferencesKey("bluetooth_voice")
        val AUTO_SCROLL = booleanPreferencesKey("auto_scroll")
        val FIND_APPS = booleanPreferencesKey("find_apps")
        val PRACTICES = stringPreferencesKey("practices")
        val EDGE_GLOW = booleanPreferencesKey("edge_glow")
        val OWN_WAKE = stringPreferencesKey("own_wake")
        val INTERRUPT_SPEAKER = booleanPreferencesKey("interrupt_speaker")
        val SLEEP_TIMER = booleanPreferencesKey("sleep_timer")
        val SEND_PLACE = booleanPreferencesKey("send_place")
        val SIDE_BY_SIDE = booleanPreferencesKey("side_by_side")
        val ANSWER_LENGTH = stringPreferencesKey("answer_length")
        val PICTURE_EVENTS = booleanPreferencesKey("picture_events")
        val CORE_TILT = booleanPreferencesKey("core_tilt")
        val CINEMA = booleanPreferencesKey("cinema")
        val WHISPER_MODE = booleanPreferencesKey("whisper_mode")
        val WHISPER_NIGHTS = booleanPreferencesKey("whisper_nights")
        val SILENCE_MEETING = booleanPreferencesKey("silence_meeting")
        val SILENCE_VIBRATE = booleanPreferencesKey("silence_vibrate")
        val STAY_AWAKE = booleanPreferencesKey("stay_awake")
        val TOPIC_BACK = booleanPreferencesKey("topic_back")
        val FIX_WRITING = booleanPreferencesKey("fix_writing")
        val FIX_TO_CLOUD = booleanPreferencesKey("fix_to_cloud")
        val ICON_FOLLOWS = booleanPreferencesKey("icon_follows")
        val CORE_FEELINGS = booleanPreferencesKey("core_feelings")
        val PERSONA_VOICES = booleanPreferencesKey("persona_voices")
        val DECLINE_TEXT = booleanPreferencesKey("decline_text")
        val AWAKE_MINUTES = stringPreferencesKey("awake_minutes")
        val PERSONA_VOICES_MAP = stringPreferencesKey("persona_voices_map")
        val DECLINE_WORDS = stringPreferencesKey("decline_words")
        val TWO_GUESSES = booleanPreferencesKey("two_guesses")
        val ASK_HELP = booleanPreferencesKey("ask_help")
        val DATES_ON = booleanPreferencesKey("dates_on")
        val HAPTICS_ON = booleanPreferencesKey("haptics_on")
        val TIMER_RINGS = booleanPreferencesKey("timer_rings")
        val CALL_NAMES = booleanPreferencesKey("call_names")
        val SHAKE_TALK = booleanPreferencesKey("shake_talk")
        val FLIP_QUIET = booleanPreferencesKey("flip_quiet")
        val GESTURES_DARK = booleanPreferencesKey("gestures_dark")
        val CALL_NAME = stringPreferencesKey("call_name")
        val PERSONA_NAMES = stringPreferencesKey("persona_names")
        val KEPT_DATES = stringPreferencesKey("kept_dates")
        val KID_NAMES = stringPreferencesKey("kid_names")
        val BORED_ON = booleanPreferencesKey("bored_on")
        val GIFTS_ON = booleanPreferencesKey("gifts_on")
        val GIFTS_TO_CLOUD = booleanPreferencesKey("gifts_to_cloud")
        val HUD_ON = booleanPreferencesKey("hud_on")
        val LATER_ON = booleanPreferencesKey("later_on")
        val TONES_ON = booleanPreferencesKey("tones_on")
        val TRAIL_ON = booleanPreferencesKey("trail_on")
        val USUAL_APP_ON = booleanPreferencesKey("usual_app_on")
        val PROMISES_ON = booleanPreferencesKey("promises_on")
        val STICKERS_ON = booleanPreferencesKey("stickers_on")
        val SNIPPETS_ON = booleanPreferencesKey("snippets_on")
        val FIND_ON_PAGE = booleanPreferencesKey("find_on_page")
        val MIRROR_ON = booleanPreferencesKey("mirror_on")
        val MIRROR_WARNED = booleanPreferencesKey("mirror_warned")
        val HUMAN_ROBOT = booleanPreferencesKey("human_robot")
        val EXPRESSIVE = booleanPreferencesKey("expressive")
        val ROBOT_AMOUNT = floatPreferencesKey("robot_amount")
        val USUAL_APPS = stringPreferencesKey("usual_apps")
        val SNIPPETS = stringPreferencesKey("snippets")
        val OUTSIDE_NOTES = booleanPreferencesKey("outside_notes")
        val PODCASTS_ON = booleanPreferencesKey("podcasts_on")
        val SLEEP_LEARN = booleanPreferencesKey("sleep_learn")
        val HUM_ON = booleanPreferencesKey("hum_on")
        val SCI_FONT = booleanPreferencesKey("sci_font")
        val TOUCH_SPARKS = booleanPreferencesKey("touch_sparks")
        val DATA_ON = booleanPreferencesKey("data_on")
        val TRANSLATE_IN = booleanPreferencesKey("translate_in")
        val TRANSLATE_ALOUD = booleanPreferencesKey("translate_aloud")
        val SLEEP_NIGHTS = stringPreferencesKey("sleep_nights")
        val SLEEP_ASKED = stringPreferencesKey("sleep_asked")
        val NOTE_APP = stringPreferencesKey("note_app")
        val TRANSLATE_APPS = stringSetPreferencesKey("translate_apps")
        val TRANSLATE_PEOPLE = stringSetPreferencesKey("translate_people")
        val POPUP_LOOK = booleanPreferencesKey("popup_look")
        val SCREEN_CALL = booleanPreferencesKey("screen_call")
        val MUTES_ON = booleanPreferencesKey("mutes_on")
        val MEETING_ALARM = booleanPreferencesKey("meeting_alarm")
        val MEETING_RULE = stringPreferencesKey("meeting_rule")
        val MEETING_MADE = stringPreferencesKey("meeting_made")
        val MUTED_CHATS = stringPreferencesKey("muted_chats")
        val KEEP_ANSWERS = booleanPreferencesKey("keep_answers")
        val KID_STORIES = booleanPreferencesKey("kid_stories")
        val CLASH_WARN = booleanPreferencesKey("clash_warn")
        val ANSWER_CARDS = booleanPreferencesKey("answer_cards")
        val SEND_LATER = booleanPreferencesKey("send_later")
        val LAST_DOWNLOAD = booleanPreferencesKey("last_download")
        val WHOSE_NUMBER = booleanPreferencesKey("whose_number")
        val BIG_TEXT = booleanPreferencesKey("big_text")
        val BIG_TEXT_DRIVING = booleanPreferencesKey("big_text_driving")
        val FILES_VOICE = booleanPreferencesKey("files_voice")
        val CELEBRATIONS = booleanPreferencesKey("celebrations")
        val BIRTHDAY = stringPreferencesKey("birthday")
        val SOUNDS = booleanPreferencesKey("sounds")
        val SOUND_LISTEN = booleanPreferencesKey("sound_listen")
        val SOUND_THINK = booleanPreferencesKey("sound_think")
        val SOUND_DONE = booleanPreferencesKey("sound_done")
        val SOUND_ERROR = booleanPreferencesKey("sound_error")
        val IF_THEN = booleanPreferencesKey("if_then")
        val GROWING = booleanPreferencesKey("growing")
        val ASK_HOW = booleanPreferencesKey("ask_how")
        val PHRASES = booleanPreferencesKey("phrases")
        val CALLER = stringPreferencesKey("caller_mode")
        val CALLER_LOCKED = booleanPreferencesKey("caller_locked")
        val CALLER_NUMBERS = booleanPreferencesKey("caller_numbers")
        val DRIVING = booleanPreferencesKey("driving")
        val SETTINGS_VOICE = booleanPreferencesKey("settings_by_voice")
        val CARS = stringSetPreferencesKey("cars")
        val DRIVING_PEOPLE = stringSetPreferencesKey("driving_people")
        val FRIENDS = booleanPreferencesKey("friends")
        val FRIENDS_NAME = stringPreferencesKey("friends_name")
        val FRIENDS_FAST = booleanPreferencesKey("friends_fast")
        val LOCKED_PERSONAL = booleanPreferencesKey("locked_personal")
        val LOCKED_CALLS = booleanPreferencesKey("locked_calls")
        val AUTO_MODES = booleanPreferencesKey("auto_modes")
        val LEARN_WORDS = booleanPreferencesKey("learn_words")
        val LEARNED = stringPreferencesKey("learned_words")
        val MODES_OFF = stringSetPreferencesKey("modes_off")
        val FRIENDS_LOCKED = booleanPreferencesKey("friends_locked")
        val OWN_APPS = booleanPreferencesKey("own_apps")
        val GAMES = booleanPreferencesKey("games")
        val GAME_AI = booleanPreferencesKey("game_ai")
        val TRANSIT = booleanPreferencesKey("transit")
        val TRANSIT_LIVE = booleanPreferencesKey("transit_live")
        val TRANSIT_SPARE = intPreferencesKey("transit_spare")
        val MY_BUS = stringPreferencesKey("my_bus")
        val HEAR_WITH = stringPreferencesKey("hear_with")
        val THINK_WITH = stringPreferencesKey("think_with")
        val MODELS_ON_MOBILE = booleanPreferencesKey("models_on_mobile")
        val CITY = stringPreferencesKey("city")
        val NEWS_FEEDS = stringSetPreferencesKey("news_feeds")
        val OWN_FEEDS = stringSetPreferencesKey("own_feeds")
        val BRIEFING = stringPreferencesKey("briefing")
        val WATCH_ON = booleanPreferencesKey("watch_on")
        val WATCH_VOICE = stringPreferencesKey("watch_voice")
        val LOCKED_READING = stringPreferencesKey("locked_reading")
        val LOCK_BUTTONS = booleanPreferencesKey("lock_buttons")
        val QUICK_TIMER = intPreferencesKey("quick_timer")
        val QUICK_ACTIONS = stringPreferencesKey("quick_actions")
        val WIDGET_ANSWER = booleanPreferencesKey("widget_answer")
        val WAZE = booleanPreferencesKey("navigate_with_waze")
        val MODEL = stringPreferencesKey("model")
        val SHARE_MEMORIES = booleanPreferencesKey("share_memories")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val ANSWER_LANGUAGE = stringPreferencesKey("answer_language")
        /** Until 1.6.41. Three seconds were the default, which was too slow. */
        val SILENCE = intPreferencesKey("silence_seconds")
        val SILENCE_2 = intPreferencesKey("silence_seconds_2")
        val SPEAK_TYPED = booleanPreferencesKey("speak_typed")
        val INTERRUPT = booleanPreferencesKey("interrupt_by_voice")
        val FOLLOW_UP_SECONDS = stringPreferencesKey("follow_up_seconds")
        val PERSONALITY = stringPreferencesKey("personality")
        val STRONG_LANGUAGE = booleanPreferencesKey("strong_language")
        val LIVING_CORE = booleanPreferencesKey("living_core")
        val RATE = floatPreferencesKey("speech_rate")
        val PITCH = floatPreferencesKey("voice_pitch")
        val ECHO = booleanPreferencesKey("voice_echo")
        val DEEP = booleanPreferencesKey("voice_deep")
        val FLOATING_CORE = booleanPreferencesKey("floating_core")
        val BOOT_SHOW = booleanPreferencesKey("boot_show")
        val ROBOTIC = booleanPreferencesKey("robotic")
        val HEBREW_VOICE = stringPreferencesKey("voice_he")
        val ENGLISH_VOICE = stringPreferencesKey("voice_en")
        val WAKE_ON = booleanPreferencesKey("wake_on")
        val WAKE_PHRASES = stringSetPreferencesKey("wake_phrases")
        val WAKE_SENSITIVITY = floatPreferencesKey("wake_sensitivity")
        val WAKE_SOUND = booleanPreferencesKey("wake_sound")
        val WAKE_VIBRATION = booleanPreferencesKey("wake_vibration")
        val WAKE_CHARGING = booleanPreferencesKey("wake_only_charging")
        val QUIET_FROM = intPreferencesKey("quiet_from")
        val QUIET_TO = intPreferencesKey("quiet_to")
        val MUTED_APPS = stringSetPreferencesKey("muted_apps")
        val SCREEN_TO_CLOUD = booleanPreferencesKey("screen_to_cloud")
        val SCREENSHOTS_ALLOWED = booleanPreferencesKey("screenshots_allowed")
        val ALERTS_TO_CLOUD = booleanPreferencesKey("alerts_to_cloud")
        val DICTATION_BUTTON = booleanPreferencesKey("dictation_button")
        val WAKE_BATTERY = intPreferencesKey("wake_min_battery")
    }
}
