package app.ultron.assistant.ui.wake

import android.app.Activity
import android.os.Bundle

/**
 * A second app icon that listens at once, for a double press of the side key. It is off until the user turns it on.
 * It takes nothing from whoever opens it: another app that starts it can only open the microphone window, like a tap.
 */
class TalkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) startActivity(WakeActivity.intent(this, WakeActivity.LISTEN).putExtra(WakeActivity.SHOW, true))
        finish()
    }
}
