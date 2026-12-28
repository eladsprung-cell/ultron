package app.ultron.assistant.core

import app.ultron.assistant.core.offline.Comparison
import app.ultron.assistant.core.offline.Heard
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.testContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccuracyTest {
    @Before fun start() { Accuracy.start(testContext()); Accuracy.clear() }

    @Test fun `counts how things ended, and keeps no words`() {
        assertEquals(null, Accuracy.everyday())
        repeat(8) { Accuracy.count(Accuracy.End.DONE) }
        Accuracy.count(Accuracy.End.ANSWERED); Accuracy.count(Accuracy.End.FAILED); Accuracy.count(Accuracy.End.REFUSED)
        assertEquals(90, Accuracy.everyday())
        Accuracy.heard("call my secret friend", 1_000)
        Accuracy.heard("call my secret friend", 9_000)
        assertEquals(80, Accuracy.everyday())
        // Something else, or much later, is no second try.
        Accuracy.heard("what time is it", 12_000); Accuracy.heard("what time is it", 90_000)
        assertEquals(80, Accuracy.everyday())
        assertFalse("secret" in Accuracy.report().toString())
    }

    @Test fun `a reading test gives words and commands`() {
        val all = listOf(Heard("turn on the flashlight", "turn on the flashlight", "turn on the flash", true, false), Heard("see you tomorrow", "see you tomorrow", "see you", null, null))
        Accuracy.read(Language.ENGLISH, true, Comparison.reading(all))
        assertEquals(Accuracy.Reading(2, 7, 1, 0, 1, 2, 0), Accuracy.reading(Language.ENGLISH, true))
        val line = Accuracy.report().last()
        assertTrue(line, "phone 100% of the words, 1 of 1 commands" in line && "own 72% of the words, 0 of 1 commands" in line)
        Accuracy.read(Language.HEBREW, false, Comparison.reading(listOf(Heard("מה השעה", null, "מה השעה", false, true))))
        assertTrue(Accuracy.report().toString(), Accuracy.report().any { "without internet" in it && "phone heard nothing" in it })
    }
}
