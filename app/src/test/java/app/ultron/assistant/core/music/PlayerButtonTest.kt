package app.ultron.assistant.core.music

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePlayers
import app.ultron.assistant.actions.MusicActions
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerButtonTest {
    private val players = FakePlayers(Playing("Songs", "Title", "Artist", true))
    private val registry = ActionRegistry(MusicActions(players).actions.toSet(), FakeDevice(granted = true))
    private suspend fun press(button: String) = registry.run("music_button", mapOf("button" to button), byUser = true)

    @Test fun `finds the button by its id or by its name in both languages`() {
        val shown = listOf("thumbs_down" to "Dislike", "x.LOOP_MODE" to "", "a" to "הפעלה אקראית", "b" to "הוספה לספרייה")
        assertEquals(2, PlayerButton.SHUFFLE.find(shown)); assertEquals(1, PlayerButton.REPEAT.find(shown)); assertEquals(3, PlayerButton.LIKE.find(shown))
        assertNull(PlayerButton.LIKE.find(listOf("dislike" to "Dislike", "remove_from_collection" to "Remove from library")))
    }

    @Test fun `presses only what the app shows, and says so when it does not`() = runTest {
        players.buttons = listOf("TOGGLE_SHUFFLE" to "Shuffle", "REMOVE_FROM_COLLECTION" to "Remove from library")
        assertEquals("I pressed shuffle in Songs.", (press("shuffle") as ActionResult.Done).message!!.english)
        assertEquals("Songs does not give me that button.", (press("repeat") as ActionResult.Failed).reason.english)
        // A second "like" must not take the like away.
        assertEquals("This song is already saved in Songs.", (press("like") as ActionResult.Done).message!!.english)
        assertEquals(listOf("TOGGLE_SHUFFLE"), players.chosen)
        players.playing = null
        assertTrue(press("shuffle") is ActionResult.Failed)
    }
}
