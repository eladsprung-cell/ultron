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
import dagger.Lazy
import app.ultron.assistant.core.command.CommandEngine
import android.os.UserManager
import android.content.IntentFilter
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import app.ultron.assistant.ui.quick.QuickSurfaces
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UltronApplication : Application() {
    // Lazy, because most of these read storage that is still locked before the first unlock after a restart.
    @Inject lateinit var quick: Lazy<QuickSurfaces>
    @Inject lateinit var routines: Lazy<Routines>
    @Inject lateinit var proactive: Lazy<Proactive>
    @Inject lateinit var leaving: Lazy<app.ultron.assistant.core.transit.LeaveAlerts>
    @Inject lateinit var friends: Lazy<app.ultron.assistant.core.friends.FriendLink>
    @Inject lateinit var sounds: Lazy<app.ultron.assistant.ui.quick.Sounds>
    @Inject lateinit var popups: Lazy<app.ultron.assistant.ui.quick.Popups>
    @Inject lateinit var haptics: Lazy<app.ultron.assistant.ui.quick.Haptics>
    @Inject lateinit var gestures: Lazy<app.ultron.assistant.core.gesture.Gestures>
    @Inject lateinit var rings: Lazy<app.ultron.assistant.ui.core.TimerRings>
    @Inject lateinit var charge: Lazy<app.ultron.assistant.ui.core.ChargeShow>
    @Inject lateinit var rules: Lazy<app.ultron.assistant.core.routine.IfThens>
    @Inject lateinit var news: Lazy<app.ultron.assistant.core.update.UpdateNews>
    @Inject lateinit var profile: Lazy<CurrentProfile>
    @Inject lateinit var engine: Lazy<ChatEngine>
    @Inject lateinit var commands: CommandEngine
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        if (getSystemService(UserManager::class.java).isUserUnlocked) return begin()
        // Only alarms and timers work until then. Android tells when the phone is unlocked for the first time.
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                unregisterReceiver(this)
                begin()
            }
        }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
    }

    private fun begin() {
        ErrorLog.start(noBackupFilesDir)
        Speed.start(this)
        app.ultron.assistant.core.Accuracy.start(this)
        quick.get().keepFresh()
        scope.launch { commands.warm() }
        scope.launch { routines.get().arm(); leaving.get().arm() }
        scope.launch { proactive.get().keepWatch() }
        friends.get().start()
        rules.get().begin()
        charge.get().begin()
        sounds.get().begin()
        haptics.get().begin()
        popups.get().begin()
        gestures.get().begin()
        rings.get().begin()
        scope.launch(kotlinx.coroutines.Dispatchers.IO) { news.get().start() }
        scope.launch { profile.get().id.collect { engine.get().startOverForNewPerson() } }
    }
}
