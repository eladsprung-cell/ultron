package app.ultron.assistant.actions

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeTranslator
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.data.UltronDatabase
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class SavedActionsTest {
    private var view: ScreenView? = null
    private var picture: ByteArray? = null
    private val screen = object : Screen {
        override val ready = true
        override fun read() = view
        override fun tap(item: ScreenItem) = false
        override fun type(item: ScreenItem, text: String) = false
        override fun enter(item: ScreenItem) = false
        override suspend fun picture() = picture
    }
    private val database = Room.inMemoryDatabaseBuilder<UltronDatabase>(testContext()).setDriver(AndroidSQLiteDriver()).build()
    private val profile = CurrentProfile()
    private val device = FakeDevice(online = false)
    private val saved = SavedItems(testContext(), database.saved(), profile, FakeTranslator(), device, CoroutineScope(Dispatchers.Unconfined))
    private val settings = SettingsStore(FakePreferences(), profile)
    private val opened = mutableListOf<String>()
    private val registry = ActionRegistry(SavedActions(testContext(), screen, saved, settings, Navigator(), { address, _ -> opened += address; true }).actions.toSet(), device)
    private fun screen(app: String, vararg labels: String) { view = ScreenView(app, "Instagram", labels.mapIndexed { i, it -> ScreenItem(i + 1, it) }) }
    private fun ActionResult.english() = when (this) { is ActionResult.Done -> message!!.english; is ActionResult.Failed -> reason.english; else -> toString() }

    @After fun close() = database.close()

    @Test fun `save, find and undo`() = runBlocking {
        screen("com.instagram.android", "Cafe Noa", "Brunch all day", "רחוב דיזנגוף 99, תל אביב")
        val done = registry.run("screen_save", byUser = true)
        assertEquals("Saved: Cafe Noa.", done.english())
        assertTrue("It never goes to the cloud", (done as ActionResult.Done).isPrivate)
        assertNotNull("The card is shown", saved.card.value)
        assertNull("No picture without asking", saved.allNow().single().picture)
        assertTrue(registry.run("saved_find", mapOf("query" to "restaurant"), byUser = true).english().startsWith("Cafe Noa, saved today from Instagram. רחוב דיזנגוף 99"))
        assertTrue("Something else belongs to the chat", registry.run("saved_find", mapOf("query" to "score of the game"), byUser = true) is ActionResult.NotUnderstood)
        registry.run("saved_undo", byUser = true)
        assertTrue(saved.allNow().isEmpty())
    }

    @Test fun `a saved website opens again`() = runBlocking {
        assertTrue(registry.run("saved_go", byUser = true).english().contains("found no such website"))
        view = ScreenView("com.android.chrome", "Chrome", listOf(ScreenItem(1, "best-pizza.co.il/menu", id = "url_bar", field = true), ScreenItem(2, "The best pizza in town")))
        registry.run("screen_save", byUser = true)
        screen("com.instagram.android", "Cafe Noa")
        registry.run("screen_save", byUser = true)
        assertEquals("Opening \"The best pizza in town\".", registry.run("saved_go", byUser = true).english())
        registry.run("saved_go", mapOf("query" to "pizza"), byUser = true)
        assertEquals(List(2) { "https://best-pizza.co.il/menu" }, opened)
    }

    @Test fun `a picture only on request, and it is deleted with the item`() = runBlocking {
        screen("com.instagram.android", "Cafe Noa")
        picture = byteArrayOf(1, 2)
        registry.run("screen_save", mapOf("picture" to true), byUser = true)
        val file = saved.pictureOf(saved.allNow().single())!!
        assertTrue(file.exists())
        saved.delete(saved.allNow().single())
        assertFalse(file.exists())
        picture = null
        assertTrue(registry.run("screen_save", mapOf("picture" to true), byUser = true).english().contains("does not allow a picture"))
    }

    @Test fun `refusals explain themselves and save nothing`() = runBlocking {
        screen("com.whatsapp", "Your login code is 482913")
        assertTrue(registry.run("screen_save", byUser = true).english().contains("password, a code or a login"))
        screen("com.leumi.leumiwallet", "Hello")
        assertTrue(registry.run("screen_save", byUser = true).english().contains("banking"))
        view = null
        assertTrue(registry.run("screen_save", byUser = true).english().contains("does not let me read"))
        screen(testContext().packageName, "Chat")
        assertTrue(registry.run("screen_save", byUser = true).english().contains("First open"))
        screen("com.instagram.android", "Cafe Noa")
        settings.update { it.copy(saveScreens = false) }
        assertTrue(registry.run("screen_save", byUser = true).toString(), registry.run("screen_save", byUser = true) !is ActionResult.Done)
        assertTrue(saved.allNow().isEmpty())
    }

    @Test fun `each person has their own`() = runBlocking {
        screen("com.instagram.android", "Cafe Noa")
        registry.run("screen_save", byUser = true)
        profile.id.value = 5
        assertTrue(saved.allNow().isEmpty())
        registry.run("screen_save", byUser = true)
        saved.deleteProfile(5)
        profile.id.value = 1
        assertEquals(1, saved.allNow().size)
    }
}
