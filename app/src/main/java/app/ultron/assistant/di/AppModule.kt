package app.ultron.assistant.di

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.permission.AndroidDeviceState
import app.ultron.assistant.core.update.GitHubReleaseSource
import app.ultron.assistant.core.update.ReleaseSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    /** Empty in stage 0. Later stages add actions with @IntoSet. */
    @Multibinds
    fun actions(): Set<UltronAction>

    @Binds
    fun deviceState(impl: AndroidDeviceState): DeviceState
}

@Module
@InstallIn(SingletonComponent::class)
interface UpdateModule {
    @Binds
    fun releaseSource(impl: GitHubReleaseSource): ReleaseSource
}
