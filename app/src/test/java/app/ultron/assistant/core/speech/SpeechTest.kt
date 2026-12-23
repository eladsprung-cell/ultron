package app.ultron.assistant.core.speech

import app.ultron.assistant.core.settings.SpeechLanguage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTest {
    @Test fun `splits mixed text by language`() {
        assertEquals(
            listOf(Language.HEBREW to "תפתח את", Language.ENGLISH to "YouTube Music", Language.HEBREW to "עכשיו, 5 דקות"),
            Language.split("תפתח את YouTube Music עכשיו, 5 דקות"),
        )
        assertEquals(listOf(Language.ENGLISH to "3 cats"), Language.split("3 cats"))
        assertEquals(listOf(null to "3.5"), Language.split("3.5"))
        assertEquals(Language.HEBREW, Language.dominant("שלחתי ל-Dan"))
        assertEquals(Language.HEBREW, Language.of("iw-IL"))
    }

    @Test fun `hands out whole sentences while text arrives`() {
        val splitter = SentenceSplitter()
        assertEquals(emptyList<String>(), splitter.add("Pi is 3.14"))
        assertEquals(listOf("Pi is 3.14.", "Really!"), splitter.add(". Really! And"))
        assertEquals("And so on", splitter.add(" so on").let { splitter.finish() })
        assertNull(splitter.finish())
        assertEquals(listOf("1. Milk"), SentenceSplitter().add("1. Milk\n"))
    }

    @Test fun `removes formatting marks`() = assertEquals("Title\nbold item", plainText("## Title\n* **bold** item"))

    @Test fun `only a lone stop word stops`() {
        listOf("Stop", "עצור!", "עצרי", "תעצרי.").forEach { assertTrue(it, isStopWord(it)) }
        assertFalse(isStopWord("stop the music"))
    }

    @Test fun `tries the old Hebrew code and skips switching on old phones`() {
        val auto = ListenOptions(SpeechLanguage.AUTO, Language.HEBREW, 3)
        assertEquals(listOf(Attempt("he-IL", true), Attempt("he-IL", false), Attempt("iw-IL", false)), attempts(auto, 35))
        assertEquals(listOf(Attempt("he-IL", false), Attempt("iw-IL", false)), attempts(auto, 33))
        assertEquals(listOf(Attempt("en-US", false)), attempts(auto.copy(language = SpeechLanguage.ENGLISH), 35))
    }

    @Test fun `marks gender only when the engine says so`() {
        assertEquals(VoiceGender.FEMALE, genderOf("he-il-x-female_1", emptySet()))
        assertEquals(VoiceGender.MALE, genderOf("abc", setOf("gender=male")))
        assertNull(genderOf("he-il-x-heb-local", setOf("networkTimeoutMs")))
    }

    @Test fun `robotic voice keeps length and never clips`() {
        val samples = ShortArray(16_000) { if (it % 100 < 50) 32_000 else -32_000 }
        val result = Sound(16_000, VoiceEffect(16_000, robotic = true, echo = false).change(samples))
        assertEquals(samples.size, result.samples.size)
        assertFalse(samples.contentEquals(result.samples))
    }

    @Test fun `reads engine sound files`() {
        val data = ByteBuffer.allocate(50).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(42).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(22_050).putInt(44_100).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(6).putShort(1).putShort(-2).putShort(3).array()
        val sound = readWav(data)!!
        assertEquals(22_050, sound.sampleRate)
        assertArrayEquals(shortArrayOf(1, -2, 3), sound.samples)
        assertNull(readWav("not a sound file".toByteArray()))
    }

    @Test fun `interrupt needs a voice louder than the echo`() {
        val detector = InterruptDetector()
        repeat(100) { assertFalse(detector.hears(1_000.0)) }
        assertFalse(detector.hears(9_000.0)) // One bang is not a voice.
        assertFalse(detector.hears(1_000.0))
        assertTrue((1..20).any { detector.hears(4_000.0) })
    }
}
