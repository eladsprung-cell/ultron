package app.ultron.assistant.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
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
}

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    @Binds fun deviceState(impl: AndroidDeviceState): DeviceState
    @Binds fun spokenTexts(impl: AndroidSpokenTexts): SpokenTexts

    companion object {
        @Provides @MainScope
        fun mainScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    @Provides @Named("gemini") fun geminiUrl(): String = "https://generativelanguage.googleapis.com"
}
