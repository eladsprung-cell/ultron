package app.ultron.assistant.core.wake

import app.ultron.assistant.testContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When the wake word needs no notification. That Android really gives sound then is checked in the emulator (android.yml). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class QuietTest {
    @Test fun `the assistant or the accessibility service is enough`() {
        val wake = Wake(testContext()) { error("not used") }
        assertFalse(wake.quiet)
        wake.controlReady()
        assertTrue(wake.quiet && wake.alwaysOn)
        wake.assistantReady()
        wake.controlGone()
        assertTrue("still the assistant", wake.quiet)
        wake.assistantGone()
        assertFalse(wake.quiet)
    }
}
