package app.ultron.assistant.di

import app.ultron.assistant.actions.UltronActions
import app.ultron.assistant.actions.PhoneToolActions
import app.ultron.assistant.actions.DateActions
import app.ultron.assistant.actions.KnowActions
import app.ultron.assistant.actions.SumActions
import app.ultron.assistant.actions.HandbookActions
import app.ultron.assistant.actions.SenseActions
import app.ultron.assistant.actions.WonderActions
import app.ultron.assistant.actions.MathActions
import app.ultron.assistant.core.phone.Earbuds
import app.ultron.assistant.core.phone.AndroidEarbuds
import app.ultron.assistant.core.routine.AndroidAlertBox
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.routine.RoutineHardware
import app.ultron.assistant.core.routine.AndroidRoutineHardware
import app.ultron.assistant.core.profile.OwnerCheck
import app.ultron.assistant.core.profile.AndroidOwnerCheck
import app.ultron.assistant.core.profile.VoicePrints
import app.ultron.assistant.core.profile.SherpaVoicePrints
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.actions.RoutineActions
import app.ultron.assistant.actions.PeopleActions
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.ultron.assistant.actions.AlarmActions
import app.ultron.assistant.actions.AppActions
import app.ultron.assistant.actions.CallActions
import app.ultron.assistant.actions.CalendarActions
import app.ultron.assistant.actions.ControlActions
import app.ultron.assistant.actions.ExtraActions
import app.ultron.assistant.actions.TeachActions
import app.ultron.assistant.actions.HelperActions
import app.ultron.assistant.core.look.PhonePictureReader
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.actions.HomeActions
import app.ultron.assistant.actions.OfflineActions
import app.ultron.assistant.actions.InfoActions
import app.ultron.assistant.actions.MusicActions
import app.ultron.assistant.actions.DeviceActions
import app.ultron.assistant.actions.DictationActions
import app.ultron.assistant.actions.ListActions
import app.ultron.assistant.actions.NotificationActions
import app.ultron.assistant.actions.ReminderActions
import app.ultron.assistant.actions.SavedActions
import app.ultron.assistant.actions.ScreenActions
import app.ultron.assistant.actions.SendActions
import app.ultron.assistant.actions.StatusActions
import app.ultron.assistant.actions.StopwatchActions
import app.ultron.assistant.actions.TimerActions
import app.ultron.assistant.actions.WakeActions
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.GeminiBrain
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.calendar.AndroidCalendarBox
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.hub.AndroidHomeNet
import app.ultron.assistant.core.hub.HomeNet
import app.ultron.assistant.core.info.AndroidPlaceFinder
import app.ultron.assistant.core.offline.AndroidMicrophone
import app.ultron.assistant.core.offline.HearingEngine
import app.ultron.assistant.core.offline.LiteRtModel
import app.ultron.assistant.core.offline.Microphone
import app.ultron.assistant.core.offline.PhoneModel
import app.ultron.assistant.core.offline.SherpaHearing
import app.ultron.assistant.core.offline.SwitchingBrain
import app.ultron.assistant.core.offline.SwitchingSpeech
import app.ultron.assistant.core.info.HttpWeb
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.info.Web
import app.ultron.assistant.core.music.AndroidPlayers
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.translate.PhoneTranslator
import app.ultron.assistant.core.translate.Translator
import app.ultron.assistant.core.control.AndroidLinks
import app.ultron.assistant.core.control.AndroidScreen
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.data.UltronDatabase
import app.ultron.assistant.core.memory.ForgetAction
import app.ultron.assistant.core.memory.RecallAction
import app.ultron.assistant.core.memory.RememberAction
import app.ultron.assistant.core.dictation.AndroidSender
import app.ultron.assistant.core.dictation.AndroidTextFields
import app.ultron.assistant.core.dictation.Sender
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.AndroidAlerts
import app.ultron.assistant.core.messages.AndroidMessageSender
import app.ultron.assistant.core.messages.AndroidRecorderScreen
import app.ultron.assistant.core.messages.AndroidSmsBox
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.RecorderScreen
import app.ultron.assistant.core.messages.SmsBox
import app.ultron.assistant.core.permission.AndroidDeviceState
import app.ultron.assistant.core.phone.AndroidContacts
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.schedule.AlarmClock
import app.ultron.assistant.core.schedule.AndroidAlarmClock
import app.ultron.assistant.core.schedule.AndroidScheduleNotifier
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.ScheduleDatabase
import app.ultron.assistant.core.schedule.ScheduleNotifier
import app.ultron.assistant.core.security.KeystoreSecretBox
import app.ultron.assistant.core.security.SecretBox
import app.ultron.assistant.core.speech.AndroidSpeaker
import app.ultron.assistant.core.speech.AndroidSpeechToText
import app.ultron.assistant.core.speech.MicrophoneInterrupt
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.speech.VoiceInterrupt
import app.ultron.assistant.core.update.GitHubReleaseSource
import app.ultron.assistant.core.update.ReleaseSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ElementsIntoSet
import dagger.multibindings.IntoSet
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Work that belongs to the whole app and not to one screen. Runs on the main thread. */
@Qualifier
annotation class MainScope

@Module
@InstallIn(SingletonComponent::class)
interface ActionsModule {
    @Binds @IntoSet fun remember(action: RememberAction): UltronAction
    @Binds @IntoSet fun recall(action: RecallAction): UltronAction
    @Binds @IntoSet fun forget(action: ForgetAction): UltronAction

    @Binds @IntoSet fun apps(group: AppActions): ActionGroup
    @Binds @IntoSet fun screen(group: ScreenActions): ActionGroup
    @Binds @IntoSet fun calls(group: CallActions): ActionGroup
    @Binds @IntoSet fun device(group: DeviceActions): ActionGroup
    @Binds @IntoSet fun status(group: StatusActions): ActionGroup
    @Binds @IntoSet fun timers(group: TimerActions): ActionGroup
    @Binds @IntoSet fun alarms(group: AlarmActions): ActionGroup
    @Binds @IntoSet fun reminders(group: ReminderActions): ActionGroup
    @Binds @IntoSet fun counts(group: app.ultron.assistant.actions.CountActions): ActionGroup
    @Binds @IntoSet fun stopwatch(group: StopwatchActions): ActionGroup
    @Binds @IntoSet fun lists(group: ListActions): ActionGroup
    @Binds @IntoSet fun wake(group: WakeActions): ActionGroup
    @Binds @IntoSet fun dictation(group: DictationActions): ActionGroup
    @Binds @IntoSet fun notifications(group: NotificationActions): ActionGroup
    @Binds @IntoSet fun info(group: InfoActions): ActionGroup
    @Binds @IntoSet fun calendar(group: CalendarActions): ActionGroup
    @Binds @IntoSet fun music(group: MusicActions): ActionGroup
    @Binds @IntoSet fun control(group: ControlActions): ActionGroup
    @Binds @IntoSet fun messages(group: SendActions): ActionGroup
    @Binds @IntoSet fun home(group: HomeActions): ActionGroup
    @Binds @IntoSet fun offline(group: OfflineActions): ActionGroup
    @Binds @IntoSet fun routines(group: RoutineActions): ActionGroup
    @Binds @IntoSet fun math(group: MathActions): ActionGroup
    @Binds @IntoSet fun sums(group: SumActions): ActionGroup
    @Binds @IntoSet fun senses(group: SenseActions): ActionGroup
    @Binds @IntoSet fun handbook(group: HandbookActions): ActionGroup
    @Binds @IntoSet fun wonder(group: WonderActions): ActionGroup
    @Binds @IntoSet fun know(group: KnowActions): ActionGroup
    @Binds @IntoSet fun dates(group: DateActions): ActionGroup
    @Binds @IntoSet fun phoneTools(group: PhoneToolActions): ActionGroup
    @Binds @IntoSet fun ultron(group: UltronActions): ActionGroup
    @Binds @IntoSet fun saved(group: SavedActions): ActionGroup
    @Binds @IntoSet fun extras(group: ExtraActions): ActionGroup
    @Binds @IntoSet fun general(group: app.ultron.assistant.actions.GeneralActions): ActionGroup
    @Binds @IntoSet fun shabbat(group: app.ultron.assistant.actions.ShabbatActions): ActionGroup
    @Binds @IntoSet fun drive(group: app.ultron.assistant.actions.DriveActions): ActionGroup
    @Binds @IntoSet fun phoneSettings(group: app.ultron.assistant.actions.SettingActions): ActionGroup
    @Binds @IntoSet fun explains(group: app.ultron.assistant.actions.WhyActions): ActionGroup
    @Binds @IntoSet fun teach(group: TeachActions): ActionGroup
    @Binds @IntoSet fun transit(group: app.ultron.assistant.actions.TransitActions): ActionGroup
    @Binds @IntoSet fun games(group: app.ultron.assistant.actions.GameActions): ActionGroup
    @Binds @IntoSet fun friends(group: app.ultron.assistant.actions.FriendActions): ActionGroup
    @Binds @IntoSet fun ownApps(group: app.ultron.assistant.actions.OwnAppActions): ActionGroup
    @Binds @IntoSet fun mindActions(group: app.ultron.assistant.actions.MindActions): ActionGroup
    @Binds @IntoSet fun media(group: app.ultron.assistant.actions.MediaActions): ActionGroup
    @Binds @IntoSet fun dayPlan(group: app.ultron.assistant.actions.DayActions): ActionGroup
    @Binds @IntoSet fun screenRecordActions(group: app.ultron.assistant.actions.ScreenRecordActions): ActionGroup
    @Binds @IntoSet fun countdownActions(group: app.ultron.assistant.actions.CountdownActions): ActionGroup
    @Binds @IntoSet fun sourceActions(group: app.ultron.assistant.actions.SourceActions): ActionGroup
    @Binds @IntoSet fun qrActions(group: app.ultron.assistant.actions.QrActions): ActionGroup
    @Binds @IntoSet fun contactActions(group: app.ultron.assistant.actions.ContactActions): ActionGroup
    @Binds fun qrReader(impl: app.ultron.assistant.core.qr.PhoneQrReader): app.ultron.assistant.core.qr.QrReader
    @Binds @IntoSet fun levelActions(group: app.ultron.assistant.actions.LevelActions): ActionGroup
    @Binds @IntoSet fun practiceActions(group: app.ultron.assistant.actions.PracticeActions): ActionGroup
    @Binds @IntoSet fun nearbyActions(group: app.ultron.assistant.actions.NearbyActions): ActionGroup
    @Binds @IntoSet fun waitingActions(group: app.ultron.assistant.actions.WaitingActions): ActionGroup
    @Binds @IntoSet fun toneActions(group: app.ultron.assistant.actions.ToneActions): ActionGroup
    @Binds @IntoSet fun leisureActions(group: app.ultron.assistant.actions.LeisureActions): ActionGroup
    @Binds @IntoSet fun pageActions(group: app.ultron.assistant.actions.PageActions): ActionGroup
    @Binds @IntoSet fun snippetActions(group: app.ultron.assistant.actions.SnippetActions): ActionGroup
    @Binds @IntoSet fun everydayActions(group: app.ultron.assistant.actions.EverydayActions): ActionGroup
    @Binds @IntoSet fun screenCallActions(group: app.ultron.assistant.actions.ScreenCallActions): ActionGroup
    @Binds @IntoSet fun scheduleMessageActions(group: app.ultron.assistant.actions.ScheduleMessageActions): ActionGroup
    @Binds @IntoSet fun dailyActions(group: app.ultron.assistant.actions.DailyActions): ActionGroup
    @Binds @IntoSet fun askActions(group: app.ultron.assistant.actions.AskActions): ActionGroup
    @Binds @IntoSet fun momentActions(group: app.ultron.assistant.actions.MomentActions): ActionGroup
    @Binds @IntoSet fun eveningActions(group: app.ultron.assistant.actions.EveningActions): ActionGroup
    @Binds @IntoSet fun pictureEventActions(group: app.ultron.assistant.actions.PictureEventActions): ActionGroup
    @Binds @IntoSet fun noteActions(group: app.ultron.assistant.actions.NoteActions): ActionGroup
    @Binds @IntoSet fun whoActions(group: app.ultron.assistant.actions.WhoActions): ActionGroup
    @Binds @IntoSet fun closeActions(group: app.ultron.assistant.actions.CloseActions): ActionGroup
    @Binds @IntoSet fun followUpActions(group: app.ultron.assistant.actions.FollowUpActions): ActionGroup
    @Binds @IntoSet fun pastCalls(group: app.ultron.assistant.actions.PastActions): ActionGroup
    @Binds @IntoSet fun inCall(group: app.ultron.assistant.actions.InCallActions): ActionGroup
    @Binds @IntoSet fun talks(group: app.ultron.assistant.actions.TalkActions): ActionGroup
    @Binds @IntoSet fun ifThen(group: app.ultron.assistant.actions.IfThenActions): ActionGroup
    @Binds @IntoSet fun helper(group: HelperActions): ActionGroup
    @Binds @IntoSet fun people(group: PeopleActions): ActionGroup

    companion object {
        @Provides @ElementsIntoSet
        fun grouped(groups: Set<@JvmSuppressWildcards ActionGroup>): Set<UltronAction> = groups.flatMap { it.actions }.toSet()
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    @Binds fun diary(impl: app.ultron.assistant.core.mind.Mind): app.ultron.assistant.core.action.Diary
    @Binds fun gate(impl: Profiles): Gate
    @Binds fun deviceState(impl: AndroidDeviceState): DeviceState
    @Binds fun scheduleNotifier(impl: AndroidScheduleNotifier): ScheduleNotifier
    @Binds fun spokenTexts(impl: AndroidSpokenTexts): SpokenTexts

    companion object {
        @Provides @MainScope
        @Singleton
        fun mainScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + app.ultron.assistant.core.ErrorLog.keepRunning("main"))

        @Provides fun now() = Now(System::currentTimeMillis)
    }
}

/** Parts that touch the network, the microphone or secrets. Tests replace this module. */
@Module
@InstallIn(SingletonComponent::class)
interface ServicesModule {
    @Binds fun releaseSource(impl: GitHubReleaseSource): ReleaseSource
    @Binds fun brain(impl: SwitchingBrain): Brain
    @Binds fun decider(impl: app.ultron.assistant.core.brain.GeminiDecider): app.ultron.assistant.core.brain.Decider
    @Binds fun secretBox(impl: KeystoreSecretBox): SecretBox
    @Binds fun speechToText(impl: SwitchingSpeech): SpeechToText
    @Binds @Named("phone") fun phoneEars(impl: app.ultron.assistant.core.speech.AndroidSpeechToText): SpeechToText
    @Binds fun phoneHearing(impl: app.ultron.assistant.core.offline.AndroidPhoneHearing): app.ultron.assistant.core.offline.PhoneHearing
    @Binds fun speaker(impl: AndroidSpeaker): Speaker
    @Binds fun contacts(impl: AndroidContacts): Contacts
    @Binds fun closer(impl: app.ultron.assistant.core.control.AndroidAppCloser): app.ultron.assistant.core.control.AppCloser
    @Binds fun alarmClock(impl: AndroidAlarmClock): AlarmClock
    @Binds @Singleton fun textFields(impl: AndroidTextFields): TextFields
    @Binds fun sender(impl: AndroidSender): Sender
    @Binds fun alerts(impl: AndroidAlerts): Alerts
    @Binds fun screen(impl: AndroidScreen): Screen
    @Binds fun links(impl: AndroidLinks): LinkOpener
    @Binds fun web(impl: HttpWeb): Web
    @Binds fun hearing(impl: SherpaHearing): HearingEngine
    @Binds fun microphone(impl: AndroidMicrophone): Microphone
    @Binds fun phoneModel(impl: LiteRtModel): PhoneModel
    @Binds fun voicePrints(impl: SherpaVoicePrints): VoicePrints
    @Binds fun ownerCheck(impl: AndroidOwnerCheck): OwnerCheck
    @Binds fun phoneSenses(impl: app.ultron.assistant.core.sense.AndroidPhoneSenses): app.ultron.assistant.core.sense.PhoneSenses
    @Binds fun routineHardware(impl: AndroidRoutineHardware): RoutineHardware
    @Binds fun transitHardware(impl: app.ultron.assistant.core.transit.AndroidTransitHardware): app.ultron.assistant.core.transit.TransitHardware
    @Binds fun friendNet(impl: app.ultron.assistant.core.friends.NtfyNet): app.ultron.assistant.core.friends.FriendNet
    @Binds fun watchNet(impl: app.ultron.assistant.core.watch.DataLayer): app.ultron.assistant.core.watch.WatchNet
    @Binds fun watchQuestion(impl: app.ultron.assistant.core.watch.QuestionOnPhone): app.ultron.assistant.core.watch.PhoneScreen
    @Binds fun tones(impl: app.ultron.assistant.core.phone.AndroidTones): app.ultron.assistant.core.phone.Tones
    @Binds fun callHistory(impl: app.ultron.assistant.core.calls.AndroidCallHistory): app.ultron.assistant.core.calls.CallHistory
    @Binds @Singleton fun callPhone(impl: app.ultron.assistant.core.calls.AndroidCallPhone): app.ultron.assistant.core.calls.CallPhone
    @Binds @Singleton fun friendHardware(impl: app.ultron.assistant.core.friends.AndroidFriendHardware): app.ultron.assistant.core.friends.FriendHardware
    @Binds fun addressFinder(impl: app.ultron.assistant.core.transit.AndroidAddressFinder): app.ultron.assistant.core.transit.AddressFinder
    @Binds fun liveBuses(impl: app.ultron.assistant.core.transit.StrideBuses): app.ultron.assistant.core.transit.LiveBuses
    @Binds fun alertBox(impl: AndroidAlertBox): AlertBox
    @Binds fun metronome(impl: app.ultron.assistant.core.phone.AndroidMetronome): app.ultron.assistant.core.phone.Metronome
    @Binds fun earbuds(impl: AndroidEarbuds): Earbuds
    @Binds fun homeNet(impl: AndroidHomeNet): HomeNet
    @Binds fun placeFinder(impl: AndroidPlaceFinder): PlaceFinder
    @Binds fun calendarBox(impl: AndroidCalendarBox): CalendarBox
    @Binds fun players(impl: AndroidPlayers): Players
    @Binds fun camera(impl: app.ultron.assistant.core.phone.AndroidCameraScreen): app.ultron.assistant.core.phone.CameraScreen
    @Binds fun fileFinder(impl: app.ultron.assistant.core.files.AndroidFileFinder): app.ultron.assistant.core.files.FileFinder
    @Binds fun fileSender(impl: app.ultron.assistant.core.files.AndroidFileSender): app.ultron.assistant.core.files.FileSender
    @Binds fun surroundings(impl: app.ultron.assistant.core.helper.AndroidSurroundings): app.ultron.assistant.core.helper.Surroundings
    @Binds fun smallModel(impl: app.ultron.assistant.core.helper.PhoneSmallModel): app.ultron.assistant.core.helper.SmallModel
    @Binds fun pictureReader(impl: PhonePictureReader): PictureReader
    @Binds fun translator(impl: PhoneTranslator): Translator
    @Binds fun smsBox(impl: AndroidSmsBox): SmsBox
    @Binds fun messageSender(impl: AndroidMessageSender): MessageSender
    @Binds fun recorderScreen(impl: AndroidRecorderScreen): RecorderScreen
    @Binds fun voiceInterrupt(impl: MicrophoneInterrupt): VoiceInterrupt
}

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): UltronDatabase =
        Room.databaseBuilder<UltronDatabase>(context, "ultron.db").setDriver(AndroidSQLiteDriver()).build()

    @Provides fun conversing(engine: dagger.Lazy<app.ultron.assistant.core.chat.ChatEngine>) = app.ultron.assistant.core.friends.Conversing { engine.get().state.value.let { it.listening || it.thinking } }
    @Provides fun chats(database: UltronDatabase) = database.chats()
    @Provides fun memories(database: UltronDatabase) = database.memories()
    @Provides fun lists(database: UltronDatabase) = database.lists()
    @Provides fun routines(database: UltronDatabase) = database.routines()
    @Provides fun saved(database: UltronDatabase) = database.saved()
    @Provides fun taught(database: UltronDatabase): app.ultron.assistant.core.teach.TaughtDao = database.taught()
    @Provides fun abilities(database: UltronDatabase) = database.abilities()
    @Provides fun notes(database: UltronDatabase) = database.notes()
    @Provides fun phrases(database: UltronDatabase) = database.phrases()
    @Provides fun habits(database: UltronDatabase) = database.habits()
    @Provides fun styles(database: UltronDatabase) = database.styles()
    @Provides fun ifThens(database: UltronDatabase) = database.ifThens()
    @Provides fun traits(database: UltronDatabase) = database.traits()
    @Provides fun happenings(database: UltronDatabase) = database.happenings()
    @Provides fun deeds(database: UltronDatabase) = database.deeds()
    @Provides fun unable(database: UltronDatabase) = database.unable()
    @Provides fun chatMessages(database: UltronDatabase) = database.chatMessages()

    @Provides @Singleton
    fun schedule(@ApplicationContext context: Context): ScheduleDatabase =
        Room.databaseBuilder<ScheduleDatabase>(context.createDeviceProtectedStorageContext(), "schedule.db")
            .setDriver(AndroidSQLiteDriver()).build()

    @Provides fun scheduled(database: ScheduleDatabase) = database.items()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    @Provides @Named("ntfy") fun ntfyUrl(): String = "https://ntfy.sh"
    @Provides @Named("gemini") fun geminiUrl(): String = "https://generativelanguage.googleapis.com"
}
