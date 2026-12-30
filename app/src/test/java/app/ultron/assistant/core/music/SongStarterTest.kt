package app.ultron.assistant.core.music

import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pretend music app. What Spotify really shows can only be checked on a phone. */
class SongStarterTest {
    private val app = "com.spotify.music"
    private val tapped = mutableListOf<String>()
    private var playing: Playing? = null
    private var sound = false
    private var opens = true
    private var view: ScreenView? = null
    private var onTap: (String) -> Unit = {}
    private var onSearch: () -> Unit = {}
    private val players = object : Players {
        override fun now() = playing
        override fun press(key: MusicKey) = false
        override fun active() = sound
        override fun search(query: String, app: String?): Boolean { if (opens) onSearch(); return opens }
    }
    private val screen = object : Screen {
        override var ready = true
        override fun read() = view
        override fun tap(item: ScreenItem): Boolean { tapped += item.name; onTap(item.name); return true }
        override fun type(item: ScreenItem, text: String) = false
        override fun enter(item: ScreenItem) = false
        override suspend fun picture() = null
    }
    private val starter = SongStarter(players, screen)
    private fun page(vararg labels: String, from: String = app) = ScreenView(from, "Spotify", labels.mapIndexed { at, label -> ScreenItem(at, label, clickable = true, top = at * 100, bottom = at * 100 + 90) })
    private fun song(title: String) = Playing("Spotify", title, "The Weeknd", true)

    @Test fun `the app plays by itself, and nothing is pressed`() = runTest {
        onSearch = { playing = song("Blinding Lights") }; view = page("Blinding Lights, Song • The Weeknd")
        assertEquals(Started.Playing(song("Blinding Lights")), starter.play("Blinding Lights", app)); assertTrue(tapped.isEmpty())
    }

    @Test fun `the app only searches, so the song is pressed`() = runTest {
        playing = song("An old song") // It came back after Ultron listened. That is not what was asked for.
        view = page("Search", "More options for Blinding Lights", "Blinding Lights Radio, Playlist", "Blinding Lights\nSong • The Weeknd", "Get Premium for Blinding Lights")
        onTap = { playing = song("Blinding Lights") }
        assertEquals(Started.Playing(song("Blinding Lights")), starter.play("Blinding Lights The Weeknd", app))
        assertEquals(listOf("Blinding Lights\nSong • The Weeknd"), tapped)
    }

    @Test fun `an artist opens a page, and its play button is pressed and not the small one at the bottom`() = runTest {
        view = page("The Weeknd, Artist")
        onTap = { if (it == "Play") playing = song("Starboy") else view = page("Follow", "Play", "Popular", "Songs", "Albums", "Home") }
        assertEquals(Started.Playing(song("Starboy")), starter.play("The Weeknd", app)); assertEquals(listOf("The Weeknd, Artist", "Play"), tapped)
        assertNull(SongResults.playButton(page("Follow", "Popular", "Songs", "Play")))
    }

    @Test fun `it says so when nothing started`() = runTest {
        view = page("Blinding Lights, Song"); assertEquals(Started.OnlySearch, starter.play("Blinding Lights", app))
        tapped.clear(); view = page("Blinding Lights, Song", from = "com.whatsapp"); assertEquals(Started.OnlySearch, starter.play("Blinding Lights", app))
        view = page("Blinding Lights, Song").copy(hasSecret = true); assertEquals(Started.OnlySearch, starter.play("Blinding Lights", app))
        assertTrue("never in another app or beside a password", tapped.isEmpty())
        opens = false; assertEquals(Started.NoApp, starter.play("Blinding Lights", app))
    }

    @Test fun `without notification access it claims nothing`() = runTest {
        onSearch = { sound = true }; assertEquals(Started.Unknown, starter.play("Blinding Lights", app))
        assertEquals("music from before", Started.Unknown, starter.play("Blinding Lights", app)); assertTrue(tapped.isEmpty())
    }

    @Test fun `the right line in both languages`() {
        fun chosen(query: String, vararg labels: String) = SongResults.choose(page(*labels), query)?.label
        assertEquals("תל אביב\nשיר • עומר אדם", chosen("תל אביב של עומר אדם", "אפשרויות נוספות עבור תל אביב", "תל אביב\nשיר • עומר אדם"))
        assertEquals("other letters", "Tel Aviv, Song • Omer Adam", chosen("עומר אדם", "Songs", "Omer Adam, Artist", "Tel Aviv, Song • Omer Adam"))
        assertEquals("Call Me Maybe, Song", chosen("call me maybe", "Share Call Me Maybe", "Call Me Maybe, Song"))
        assertNull(chosen("jazz", "Home", "Library", "Buy jazz now"))
    }
}
