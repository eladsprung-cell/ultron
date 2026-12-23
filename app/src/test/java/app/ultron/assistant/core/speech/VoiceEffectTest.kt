package app.ultron.assistant.core.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceEffectTest {
    private val rate = 22_050
    private val voice = ShortArray(rate) { (12_000 * sin(2 * PI * 150 * it / rate)).toInt().toShort() }

    @Test fun `pieces sound the same as one long sound`() {
        val whole = VoiceEffect(rate, robotic = true, echo = true).change(voice)
        val pieces = VoiceEffect(rate, robotic = true, echo = true).let { effect -> voice.toList().chunked(777).flatMap { effect.change(it.toShortArray()).toList() } }
        assertArrayEquals(whole, pieces.toShortArray())
    }

    @Test fun `the echo comes back softer and fades out`() {
        val effect = VoiceEffect(rate, robotic = false, echo = true)
        val click = ShortArray(rate / 2).also { it[0] = 10_000 }
        val out = effect.change(click)
        val back = rate * 170 / 1_000
        assertEquals(10_000, out[0].toInt()); assertEquals(3_800, out[back].toInt()); assertTrue(out[back * 2] in 1_400..1_450)
        assertTrue("it ends", effect.end().takeLast(100).all { abs(it.toInt()) < 100 })
        assertEquals(0, VoiceEffect(rate, robotic = true, echo = false).end().size)
    }

    @Test fun `loud sound stays inside the limits, and it is fast`() {
        val loud = ShortArray(rate * 10) { if (it / 50 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val effect = VoiceEffect(rate, robotic = true, echo = true); effect.change(loud)
        val began = System.nanoTime(); val out = effect.change(loud); val millis = (System.nanoTime() - began) / 1_000_000
        println("10 seconds of sound changed in $millis ms"); assertTrue("$millis ms", millis < 1_000)
        // A jump from the top to the bottom in one step is only right where the sound itself jumps.
        assertTrue((1 until out.size).filter { it % 50 != 0 }.count { abs(out[it] - out[it - 1]) > 40_000 } == 0)
    }
}
