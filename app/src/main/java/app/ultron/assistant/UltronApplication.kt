package app.ultron.assistant

import android.app.Application
import app.ultron.assistant.ui.quick.QuickSurfaces
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UltronApplication : Application() {
    @Inject lateinit var quick: QuickSurfaces

    override fun onCreate() {
        super.onCreate()
        quick.keepFresh()
    }
}
