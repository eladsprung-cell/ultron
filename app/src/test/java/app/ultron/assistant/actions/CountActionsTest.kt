package app.ultron.assistant.actions

import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.FakeMetronome
import app.ultron.assistant.FakePlayers
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.handy.Counters
import app.ultron.assistant.core.phone.Intervals
import app.ultron.assistant.core.phone.Metronome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class CountActionsTest {
    private val device = FakeDevice()
    private val metronome = FakeMetronome()
    private fun registry(group: ActionGroup) = ActionRegistry(group.actions.toSet(), device)
    private fun ActionResult.english() = when (this) { is ActionResult.Done -> message!!.english; is ActionResult.Failed -> reason.english; else -> toString() }
    private fun counters() = Counters(ApplicationProvider.getApplicationContext())
    private fun group() = registry(CountActions(counters(), metronome))
    private fun run(id: String, vararg values: Pair<String, Any>): String = runBlocking { group().run(id, mapOf(*values)).english() }

    @Test fun `counters add up, keep their names and stay after a restart`() {
        assertTrue("not counted" in run("counter_read"))
        assertEquals("The counter is at 1.", run("counter_add"))
        assertEquals("The counter is at 6.", run("counter_add", "by" to 5.0))
        assertEquals("The counter is at 4.", run("counter_add", "by" to 2.0, "down" to true))
        assertEquals("Pushups: 10.", run("counter_add", "name" to "pushups", "by" to 10.0))
        assertEquals("Pushups: 10.", run("counter_read", "name" to "Pushups"))
        assertEquals("The counter is at 4.", run("counter_read"))
        assertEquals("Reset. It was 4.", run("counter_reset"))
        assertEquals("pushups 10.", run("counter_read"))
        assertTrue("whole numbers" in run("counter_add", "by" to 0.5))
    }

    @Test fun `the metronome starts, changes and stops`() {
        assertTrue("120 a minute" in run("metronome_start", "beats" to 120.0)); assertEquals(120, metronome.beats)
        assertTrue("between 30 and 240" in run("metronome_start", "beats" to 500.0)); assertEquals(120, metronome.beats)
        assertEquals("Stopped.", run("metronome_stop")); assertTrue("not on" in run("metronome_stop"))
        run("metronome_start"); val players = FakePlayers()
        runBlocking { registry(MusicActions(players, metronome = metronome)).run("stop_now", emptyMap()) }
        assertEquals(null, metronome.beats)
    }

    @Test fun `a training starts, says its plan and stops`() {
        run("interval_start", "work" to 40.0, "rest" to 20.0, "rounds" to 3.0).let { assertTrue(it, "3 rounds: 40 seconds of work, 20 of rest" in it) }
        assertEquals(Intervals(40, 20, 3), metronome.plan)
        assertEquals("Stopped.", run("metronome_stop")); assertEquals(null, metronome.plan)
        assertTrue("at least" in run("interval_start", "work" to 2.0, "rest" to 10.0)); assertTrue("up to an hour" in run("interval_start", "work" to 600.0, "rest" to 60.0, "rounds" to 10.0))
        assertEquals("nothing started", null, metronome.plan)
    }

    @Test fun `every part of a training has exactly its seconds`() {
        val plan = Intervals(20, 10, 8); val sounds = plan.sounds().toList()
        assertEquals("the end is one more sound", plan.seconds + 1, sounds.size); assertEquals(10 + 8 * 20 + 7 * 10, plan.seconds)
        assertEquals((0 until 8).map { 10 + it * 30 }, sounds.indices.filter { sounds[it] == Intervals.Sound.WORK })
        assertEquals((0 until 7).map { 30 + it * 30 }, sounds.indices.filter { sounds[it] == Intervals.Sound.REST })
        assertEquals("three ticks before the start", listOf(7, 8, 9), sounds.indices.filter { it < 10 && sounds[it] == Intervals.Sound.TICK })
        assertEquals(Intervals.Sound.END, sounds.last())
        for (sound in Intervals.Sound.entries) sound.samples(1_000).let { assertEquals(1_000, it.size); assertEquals("no crack at the end", 0, it.last().toInt()) }
    }

    @Test fun `a beat has exactly the right length and begins with the click`() {
        for (beats in listOf(30, 100, 240)) Metronome.beat(beats).let { sound ->
            assertEquals(60.0 / beats, sound.size / Metronome.RATE.toDouble(), 0.0001)
            assertTrue(sound.take(200).any { it > 10_000 }); assertTrue(sound.drop(Metronome.RATE / 20).all { it == 0.toShort() })
        }
    }

    @Test fun `letters follow each other`() {
        assertEquals("N.", run("letter_next", "letter" to "m")); assertEquals("מ.", run("letter_next", "letter" to "ל")); assertEquals("ר.", run("letter_next", "letter" to "שין", "before" to true))
        assertTrue("last letter" in run("letter_next", "letter" to "z")); assertTrue("first letter" in run("letter_next", "letter" to "א", "before" to true))
        assertTrue(runBlocking { group().run("letter_next", mapOf("letter" to "monday")) } is ActionResult.NotUnderstood)
    }
}
