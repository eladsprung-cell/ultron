package app.ultron.assistant.core.wake

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real models on real sound files. The files are made by wakeword/samples.py. */
class WakeTest {
    private fun model(name: String) = File("src/main/assets/wake/$name.onnx").readBytes()

    private fun sound(name: String): List<ShortArray> {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/wake/$name.wav")).readBytes().drop(44).toByteArray()
        val samples = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        return samples.toList().chunked(CHUNK).filter { it.size == CHUNK }.map { it.toShortArray() }
    }

    private fun scores(phrase: String, chunks: List<ShortArray>): List<Float?> =
        WakeFeatures(model("mel"), model("embedding")).use { features ->
            WakeModel(WakePhrase(phrase, phrase, true), model(phrase)).use { model ->
                chunks.map { chunk -> features.add(chunk)?.let(model::score) }
            }
        }

    private fun wakes(phrase: String, chunks: List<ShortArray>, sensitivity: Float = 0.5f): Int {
        val decision = WakeDecision(WakeDecision.threshold(sensitivity, WakePhrases.BUILT_IN.first { it.id == phrase }.stricter))
        return scores(phrase, chunks).count { it != null && decision.add(it) }
    }

    @Test fun `each phrase wakes once, and not from similar words`() {
        assertEquals(1, wakes("hey_ultron", sound("hey_ultron")))
        assertEquals(1, wakes("hey_ultron_he", sound("hey_ultron_he")))
        listOf("hey_ultron", "hey_ultron_he").forEach { assertEquals(it, 0, wakes(it, sound("other"))) }
    }

    /** A creaking door, a yawn and a cymbal, all barely heard in a quiet room (CC0, from FSD50K). Each of them woke version 1.6.1. */
    @Test fun `quiet sounds of a room do not wake it, also at the highest sensitivity`() {
        for (name in listOf("room_door", "room_yawn", "room_cymbal")) for (phrase in WakePhrases.BUILT_IN) assertEquals("$name ${phrase.name}", 0, wakes(phrase.id, sound(name), 1f))
        for (phrase in WakePhrases.BUILT_IN) assertEquals("${phrase.name} still wakes", 1, wakes(phrase.id, sound(phrase.id), 1f))
    }

    /** A song (CC0, from FSD50K) with the phrase in it, which the usual model does not hear. */
    @Test fun `over the phone's own music a second model hears more`() {
        assertEquals(0, wakes("hey_ultron", sound("over_music"), 1f))
        fun heard(name: String, playing: Boolean) = WakeFeatures(model("mel"), model("embedding")).use { features ->
            ExtraEar(WakePhrases.BUILT_IN, { WakeDecision.threshold(1f, it.withMusic!!) }) { WakeModel(it, model("${it.id}_music")) }.use { ear ->
                ear.needed = playing
                sound(name).count { chunk -> features.add(chunk)?.let(ear::woke) != null }
            }
        }
        assertEquals(1, heard("over_music", true))
        assertEquals("not used without music", 0, heard("over_music", false))
        listOf("other", "room_door", "room_yawn", "room_cymbal").forEach { assertEquals(it, 0, heard(it, true)) }
    }

    /** A running tap (Speech Commands, CC BY 4.0) with the phrase in it, which the usual model does not hear. */
    @Test fun `in steady noise a third model hears more`() {
        assertEquals(0, wakes("hey_ultron", sound("over_water"), 1f))
        fun heard(name: String, noisy: Boolean) = WakeFeatures(model("mel"), model("embedding")).use { features ->
            ExtraEar(WakePhrases.BUILT_IN, { it.inNoise }) { WakeModel(it, model("${it.id}_noise")) }.use { ear ->
                ear.needed = noisy
                features.neverWait = noisy
                sound(name).count { chunk -> features.add(chunk)?.let(ear::woke) != null }
            }
        }
        assertEquals(1, heard("over_water", true))
        assertEquals("not used in a quiet room", 0, heard("over_water", false))
        listOf("other", "room_door", "room_yawn", "room_cymbal").forEach { assertEquals(it, 0, heard(it, true)) }
    }

    @Test fun `only noise that goes on counts as noise`() {
        val steady = SteadyNoise()
        repeat(3) { assertFalse(steady.add(300f)) }
        assertTrue(steady.add(300f))
        assertTrue("a little quieter", steady.add(60f))
        assertFalse(steady.add(10f))
        // Speech: loud words with quiet between them.
        repeat(20) { assertFalse(steady.add(if (it % 3 == 0) 15f else 900f)) }
        // Right after a start there is nothing to judge by.
        assertFalse(SteadyNoise().run { add(0f); add(5_000f) })
    }

    @Test fun `the phone calculates the same scores as the training`() {
        val expected = checkNotNull(javaClass.getResourceAsStream("/wake/hey_ultron.txt")).bufferedReader().readText().trim().split(' ').map(String::toFloat)
        val found = scores("hey_ultron", sound("hey_ultron"))
        assertEquals(expected.size, found.size)
        // The first two seconds have no full history yet.
        found.indices.drop(STEPS + 9).forEach { i -> found[i]?.let { assertEquals("piece $i", expected[i], it, 0.02f) } }
        assertTrue(found.any { it != null && it > 0.8f })
    }

    @Test fun `silence costs almost nothing`() {
        val quiet = List(100) { ShortArray(CHUNK) { i -> ((i * 7919) % 5 - 2).toShort() } }
        assertTrue(scores("hey_ultron", quiet).count { it != null } < 15)
    }

    @Test fun `only fitting model files are accepted`() {
        assertEquals("Hey Ultron", WakeModel.check(model("hey_ultron"), "a.onnx"))
        assertNull(WakeModel.check(model("mel"), "mel.onnx"))
        assertNull(WakeModel.check("not a model".toByteArray(), "x.onnx"))
    }

    @Test fun `one high score alone does not wake, and it rests after waking`() {
        val decision = WakeDecision(0.5f)
        assertEquals(listOf(false, false, false, true), listOf(0.9f, 0.1f, 0.8f, 0.8f).map(decision::add))
        assertFalse((1..WakeDecision.REST).any { decision.add(1f) })
        assertTrue(WakeDecision.threshold(1f) < WakeDecision.threshold(0f))
    }

    @Test fun `the wake word is removed from the command`() {
        assertEquals("timer for 1 minute", withoutWakeWord("Hey Ultron, timer for 1 minute"))
        assertEquals("טיימר לדקה", withoutWakeWord("היי אולטרון טיימר לדקה"))
        assertEquals("טיימר לדקה", withoutWakeWord("טרון, טיימר לדקה"))
        assertEquals("Hey, what's up?", withoutWakeWord("Hey, what's up?"))
        assertEquals("רוני צריך חלב", withoutWakeWord("רוני צריך חלב"))
    }

    @Test fun `quiet hours can cross midnight`() {
        assertTrue(inQuietHours(LocalTime.of(2, 0), 23, 7))
        assertTrue(inQuietHours(LocalTime.of(23, 0), 23, 7))
        assertFalse(inQuietHours(LocalTime.of(7, 0), 23, 7))
        assertFalse(inQuietHours(LocalTime.of(3, 0), 0, 0))
        assertTrue(inQuietHours(LocalTime.of(13, 30), 13, 15))
    }
}
