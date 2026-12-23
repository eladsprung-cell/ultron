package app.ultron.assistant.core.handy

import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.dictation.Spot
import app.ultron.assistant.core.files.AndroidFileSender
import app.ultron.assistant.core.files.FileKind
import app.ultron.assistant.core.files.FileRules
import app.ultron.assistant.core.files.FileWish
import app.ultron.assistant.core.music.LikeNames
import app.ultron.assistant.core.phone.CameraButtons
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class ButtonsAndFilesTest {
    private val now = LocalDateTime.of(2026, 12, 23, 15, 0)
    private fun button(label: String, id: String = "", x: Int = 500) = Spot(id, label, true, true, x, 1900, x + 100, 2000)

    @Test fun `the shutter is found by its name in both languages, and never guessed`() {
        listOf("Take picture", "Shutter", "Capture", "Take a photo", "צילום תמונה", "לחצן צילום", "צלם").forEach { assertNotNull(it, CameraButtons.photo(listOf(button(it), button("Gallery", x = 0), button("Photo mode", x = 900)))) }
        listOf("Gallery", "Settings", "Video mode", "Shutter sound", "הגדרות", "מצב צילום").forEach { assertNull(it, CameraButtons.photo(listOf(button(it)))) }
        assertNull("two of them", CameraButtons.photo(listOf(button("Take picture"), button("Capture", x = 800))))
        assertEquals("", CameraButtons.photo(listOf(button("", "normal_center_button"), button("Gallery", x = 0)))!!.label)
        assertNull("recording", CameraButtons.photo(listOf(button("Take picture"), button("Stop recording", x = 800))))
        assertNotNull(CameraButtons.stop(listOf(button("הפסק הקלטה")))); assertNotNull(CameraButtons.record(listOf(button("Start recording")))); assertNotNull(CameraButtons.front(listOf(button("Switch to front camera"))))
        assertNull(CameraButtons.front(listOf(button("Switch to rear camera"))))
    }

    @Test fun `times and names of files`() {
        fun wish(text: String) = FileWish.read(FileKind.FILE, text, now)
        assertEquals(LocalDateTime.of(2026, 12, 22, 0, 0), wish("yesterday").from); assertEquals(LocalDateTime.of(2026, 12, 23, 0, 0), wish("אתמול").to)
        assertEquals(LocalDateTime.of(2026, 12, 23, 4, 0), wish("this morning").from); assertEquals(LocalDateTime.of(2026, 12, 21, 0, 0), wish("שלשום").from)
        assertEquals("invoice", wish("invoice from last week").name); assertNull(wish("invoice").from); assertEquals("", wish("הבוקר").name)
    }

    @Test fun `hidden, secure and banking files are skipped`() {
        assertTrue(FileRules.allowed("DCIM/Camera/", "IMG_1.jpg", "com.sec.android.app.camera"))
        listOf(Triple("DCIM/.hidden/", "a.jpg", null), Triple("Secure Folder/", "a.jpg", null), Triple("Pictures/", ".secret.jpg", null), Triple("Pictures/", "a.jpg", "com.mybank.app"), Triple("Private/", "a.jpg", null)).forEach { (path, name, owner) -> assertFalse("$path$name", FileRules.allowed(path, name, owner)) }
    }

    @Test fun `a file is sent by a press only on the right page with the right person`() {
        val send = button("Send", "send", 900); val caption = Spot("caption", "Add a caption…", true, true, 100, 1900, 800, 2000); val name = Spot("", "Dani Cohen", false, true, 100, 1800, 400, 1850)
        assertNotNull(AndroidFileSender.ready(listOf(send, caption, name), "Dani Cohen"))
        assertNull(AndroidFileSender.ready(listOf(send, caption, name), "Mom")); assertNull(AndroidFileSender.ready(listOf(send, name), "Dani Cohen"))
    }

    @Test fun `only a like is ever pressed, never taking one away`() {
        listOf("Like", "Add to Liked Songs", "Thumbs up", "THUMBS_UP", "אהבתי", "Favorite").forEach { assertTrue(it, LikeNames.fits(it)) }
        listOf("Unlike", "Dislike", "Thumbs down", "Remove from Liked Songs", "Shuffle", "Repeat", "הסרת לייק").forEach { assertFalse(it, LikeNames.fits(it)) }
    }

    @Test fun `the new sentences are understood in both languages`() {
        val engine = CommandEngine()
        fun check(text: String, id: String, vararg arguments: Pair<String, Any>) { val call = engine.parse(text, now).singleOrNull(); assertEquals(text, id, call?.id); arguments.forEach { (key, value) -> assertEquals("$text: $key", value.toString().lowercase(), call!!.arguments[key].toString().removeSuffix(".0").lowercase()) } }
        check("selfie in 3 seconds", "camera_shoot", "side" to "front", "seconds" to 3); check("סלפי בעוד 3 שניות", "camera_shoot", "side" to "front", "seconds" to 3)
        check("stop the video", "camera_stop"); check("תעצור את הסרטון", "camera_stop"); check("start a video", "camera_shoot", "mode" to "video")
        check("Send Dani the last photo", "file_send", "kind" to "photo", "contact" to "Dani"); check("תשלח לדני את התמונה האחרונה", "file_send", "kind" to "photo", "contact" to "דני")
        check("send the last photo to myself", "file_send", "contact" to "myself"); check("תשלח לעצמי את התמונה האחרונה", "file_send", "contact" to "עצמי")
        check("find the PDF from yesterday", "file_find", "kind" to "pdf", "which" to "yesterday"); check("show me the photos from this morning", "file_find", "kind" to "photo", "which" to "this morning"); check("תראה לי את התמונות מהבוקר", "file_find", "kind" to "photo")
        check("save this song to my running playlist", "music_save", "playlist" to "running"); check("תוסיף את השיר לפלייליסט ריצה", "music_save", "playlist" to "ריצה"); check("תעשה לייק לשיר", "music_like")
        check("my birthday is on March 5", "birthday_set"); check("יום ההולדת שלי ב-5 במרץ", "birthday_set")
        assertTrue(engine.parse("send Dani the last bus is at 5", now).none { it.id == "file_send" }); assertTrue(engine.parse("find pictures of a blue car", now).none { it.id == "file_find" })
    }
}
