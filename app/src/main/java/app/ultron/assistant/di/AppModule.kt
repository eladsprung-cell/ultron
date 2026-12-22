package app.ultron.assistant.di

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
import app.ultron.assistant.actions.DeviceActions
import app.ultron.assistant.actions.ListActions
import app.ultron.assistant.actions.ReminderActions
import app.ultron.assistant.actions.ScreenActions
import app.ultron.assistant.actions.StatusActions
import app.ultron.assistant.actions.StopwatchActions
import app.ultron.assistant.actions.TimerActions
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.GeminiBrain
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.data.UltronDatabase
import app.ultron.assistant.core.memory.ForgetAction
import app.ultron.assistant.core.memory.RecallAction
import app.ultron.assistant.core.memory.RememberAction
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
    @Binds @IntoSet fun stopwatch(group: StopwatchActions): ActionGroup
    @Binds @IntoSet fun lists(group: ListActions): ActionGroup

    companion object {
        @Provides @ElementsIntoSet
        fun grouped(groups: Set<@JvmSuppressWildcards ActionGroup>): Set<UltronAction> = groups.flatMap { it.actions }.toSet()
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    @Binds fun deviceState(impl: AndroidDeviceState): DeviceState
    @Binds fun scheduleNotifier(impl: AndroidScheduleNotifier): ScheduleNotifier
    @Binds fun spokenTexts(impl: AndroidSpokenTexts): SpokenTexts

    companion object {
        @Provides @MainScope
        @Singleton
        fun mainScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        @Provides fun now() = Now(System::currentTimeMillis)
    }
}

/** Parts that touch the network, the microphone or secrets. Tests replace this module. */
@Module
@InstallIn(SingletonComponent::class)
interface ServicesModule {
    @Binds fun releaseSource(impl: GitHubReleaseSource): ReleaseSource
    @Binds fun brain(impl: GeminiBrain): Brain
    @Binds fun secretBox(impl: KeystoreSecretBox): SecretBox
    @Binds fun speechToText(impl: AndroidSpeechToText): SpeechToText
    @Binds fun speaker(impl: AndroidSpeaker): Speaker
    @Binds fun contacts(impl: AndroidContacts): Contacts
    @Binds fun alarmClock(impl: AndroidAlarmClock): AlarmClock
    @Binds fun voiceInterrupt(impl: MicrophoneInterrupt): VoiceInterrupt
}

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): UltronDatabase =
        Room.databaseBuilder<UltronDatabase>(context, "ultron.db").setDriver(AndroidSQLiteDriver()).build()

    @Provides fun chats(database: UltronDatabase) = database.chats()
    @Provides fun memories(database: UltronDatabase) = database.memories()
    @Provides fun lists(database: UltronDatabase) = database.lists()

    @Provides @Singleton
    fun schedule(@ApplicationContext context: Context): ScheduleDatabase =
        Room.databaseBuilder<ScheduleDatabase>(context.createDeviceProtectedStorageContext(), "schedule.db")
            .setDriver(AndroidSQLiteDriver()).build()

    @Provides fun scheduled(database: ScheduleDatabase) = database.items()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    @Provides @Named("gemini") fun geminiUrl(): String = "https://generativelanguage.googleapis.com"
}
