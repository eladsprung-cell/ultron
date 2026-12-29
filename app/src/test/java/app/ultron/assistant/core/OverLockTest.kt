package app.ultron.assistant.core

import android.app.KeyguardManager
import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.core.permission.openOverLock
import app.ultron.assistant.ui.ring.RingActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OverLockTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun open() = app.openOverLock(Intent(app, RingActivity::class.java))

    @Test fun `an alarm opens its own screen on a locked phone, without the full screen switch`() {
        ShadowSettings.setCanDrawOverlays(true)
        assertFalse("Not over what the user is doing", open())
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        assertTrue(open())
        assertEquals(RingActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
        ShadowSettings.setCanDrawOverlays(false)
        assertFalse(open())
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
