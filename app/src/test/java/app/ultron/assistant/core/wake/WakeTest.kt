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

    private fun wakes(phrase: String, chunks: List<ShortArray>): Int {
        val decision = WakeDecision(WakeDecision.threshold(0.5f, WakePhrases.BUILT_IN.first { it.id == phrase }.stricter))
        return scores(phrase, chunks).count { it != null && decision.add(it) }
    }

    @Test fun `each phrase wakes once, and not from similar words`() {
        assertEquals(1, wakes("hey_ultron", sound("hey_ultron")))
        assertEquals(1, wakes("hey_ultron_he", sound("hey_ultron_he")))
        listOf("hey_ultron", "hey_ultron_he").forEach { assertEquals(it, 0, wakes(it, sound("other"))) }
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
