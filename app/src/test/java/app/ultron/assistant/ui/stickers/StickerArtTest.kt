package app.ultron.assistant.ui.stickers

import android.content.Context
import app.ultron.assistant.core.looks.StickerFiles
import app.ultron.assistant.core.looks.StickerPack
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rules of WhatsApp for sticker files. One sticker that breaks them makes it refuse the whole pack. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class StickerArtTest {
    private fun check(pack: StickerPack, most: Int) = runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>()
        assertTrue(StickerArt.make(context, pack) {})
        val all = StickerFiles.all(context, pack); val folder = StickerFiles.folder(context, pack)
        assertEquals("every sticker in both languages", Sticker.entries.size * 2, all.size); assertTrue(all.size in 3..30)
        assertTrue(File(folder, StickerFiles.TRAY).length() in 1..50_000)
        for ((name, emoji) in all) {
            val data = File(folder, name).readBytes()
            assertTrue("$name ${data.size}", data.size in 1..most); assertTrue(emoji.isNotBlank())
            assertEquals("RIFF", String(data, 0, 4, Charsets.ISO_8859_1)); assertEquals("WEBP", String(data, 8, 4, Charsets.ISO_8859_1))
        }
        File("build/stickers/${pack.id}").let { folder.copyRecursively(it, overwrite = true) }
        Unit
    }

    @Test fun `still stickers fit`() = check(StickerPack.STILL, 100 * 1_024)
    @Test fun `moving stickers fit`() = check(StickerPack.MOVING, 500 * 1_024)
}
