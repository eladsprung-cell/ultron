package app.ultron.assistant.core.situation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.FakeCalendar
import app.ultron.assistant.FakeEarbuds
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SituationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SettingsStore(FakePreferences())
    private val earbuds = FakeEarbuds()
    private var granted = true
    private val noon = LocalDateTime.of(2026, 12, 28, 12, 0)
    private val calendar = FakeCalendar(CalendarEvent(1, "secret", noon.minusMinutes(10), noon.plusMinutes(20), false))
    private val modes = Situations(context, settings, calendar, object : DeviceState {
        override fun isGranted(permission: AppPermission) = granted
        override fun isOnline() = true
        override fun isLocked() = false
    }, earbuds).apply { time = { noon }; silenced = { false }; noise = { 0f } }

    @Before fun reset() = runBlocking { settings.update { it.copy(autoModes = true, modesOff = emptySet()) } }

    @Test fun `an event alone is no meeting, and neither is a silenced phone`() = runBlocking {
        assertNull(modes.now())
        modes.silenced = { true }
        assertEquals(Situation.MEETING, modes.now())
        granted = false
        assertNull(modes.now())
        granted = true
        modes.time = { noon.plusHours(2) }
        assertNull(modes.now())
    }

    @Test fun `noise and night change the voice, but not in earbuds`() = runBlocking {
        modes.noise = { 200f }
        assertEquals(Situation.NOISE, modes.now())
        modes.noise = { 20f }
        assertNull(modes.now())
        modes.time = { noon.withHour(23) }
        assertEquals(Situation.NIGHT, modes.now())
        earbuds.name = "Buds"
        assertNull(modes.now())
        earbuds.name = null
        settings.update { it.copy(autoModes = false) }
        assertNull(modes.now())
    }

    @Test fun `two corrections turn a mode off, and a first louder is no correction`() = runBlocking {
        modes.time = { noon.withHour(2) }
        modes.now() // "Louder", with no answer before it.
        assertNull(modes.corrected("volume_up"))
        repeat(2) { round ->
            modes.now() // An answer in a soft voice.
            modes.now() // "Louder."
            val said = modes.corrected("volume_up")
            if (round == 0) assertNull(said) else assertNotNull(said)
        }
        assertNull(modes.now())
        assertEquals(setOf("NIGHT"), settings.current().modesOff)
    }

    @Test fun `another command is no correction`() = runBlocking {
        modes.time = { noon.withHour(2) }
        modes.now(); modes.now()
        assertNull(modes.corrected("volume_down"))
        assertNull(modes.corrected("flashlight"))
        assertEquals(emptySet<String>(), settings.current().modesOff)
    }
}
