package app.ultron.assistant

import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.Proactive
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.Speed
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.profile.CurrentProfile
import android.app.Application
import app.ultron.assistant.ui.quick.QuickSurfaces
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UltronApplication : Application() {
    @Inject lateinit var quick: QuickSurfaces
    @Inject lateinit var routines: Routines
    @Inject lateinit var proactive: Proactive
    @Inject lateinit var profile: CurrentProfile
    @Inject lateinit var engine: ChatEngine
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        ErrorLog.start(noBackupFilesDir)
        Speed.start(this)
        quick.keepFresh()
        scope.launch { routines.arm(); proactive.look() }
        scope.launch { profile.id.collect { engine.startOverForNewPerson() } }
    }
}
