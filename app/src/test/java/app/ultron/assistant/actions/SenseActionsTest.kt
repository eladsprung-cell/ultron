package app.ultron.assistant.actions

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeSenses
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.sense.PhoneSenses.Sense
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class SenseActionsTest {
    private suspend fun say(id: String, vararg felt: Pair<Sense, FloatArray?>) = when (val result = ActionRegistry(SenseActions(FakeSenses(*felt)).actions.toSet(), FakeDevice()).run(id)) {
        is ActionResult.Done -> result.message!!.english; is ActionResult.Failed -> result.reason.english; else -> "$result"
    }
    /** Lying flat and turned clockwise from north, seen from above. */
    private fun turned(degrees: Int) = Math.toRadians(-degrees / 2.0).let { floatArrayOf(0f, 0f, sin(it).toFloat(), cos(it).toFloat()) }

    @Test fun `the compass names the way`() = runTest {
        for ((degrees, way) in mapOf(0 to "north,", 44 to "north-east", 90 to "east", 180 to "south,", 225 to "south-west", 270 to "west", 350 to "north,"))
            say("compass_read", Sense.ROTATION to turned(degrees)).let { assertTrue("$degrees: $it", "points $way" in it) }
        val half = Math.toRadians(45.0)
        assertTrue("flat" in say("compass_read", Sense.ROTATION to floatArrayOf(sin(half).toFloat(), 0f, 0f, cos(half).toFloat())))
        assertEquals("This phone has no such sensor.", say("compass_read")); assertTrue("did not answer" in say("compass_read", Sense.ROTATION to null))
    }

    @Test fun `the level tells how much and which side`() = runTest {
        assertEquals("It is level.", say("level_check", Sense.GRAVITY to floatArrayOf(0.02f, 0.03f, 9.81f)))
        assertEquals("It leans 5.8 degrees. The top side of the phone is higher.", say("level_check", Sense.GRAVITY to floatArrayOf(0f, 1f, 9.8f)))
        assertEquals("It leans 5.8 degrees. The left side of the phone is higher.", say("level_check", Sense.GRAVITY to floatArrayOf(-1f, 0f, 9.8f)))
        assertTrue("standing" in say("level_check", Sense.GRAVITY to floatArrayOf(0f, 9.8f, 0f)))
    }

    @Test fun `light and air`() = runTest {
        assertEquals("About 0.3 lux. It is almost dark.", say("light_level", Sense.LIGHT to floatArrayOf(0.3f)))
        assertTrue("For comparison" in say("light_level", Sense.LIGHT to floatArrayOf(250f))); assertTrue("sunlight" in say("light_level", Sense.LIGHT to floatArrayOf(60_000f)))
        assertTrue("1009 hectopascals" in say("air_pressure", Sense.PRESSURE to floatArrayOf(1008.7f)))
    }
}
