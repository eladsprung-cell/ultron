package app.ultron.assistant.ui.core

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSurroundings
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import app.ultron.assistant.FakeChatDao
import app.ultron.assistant.FakeMemoryDao
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.Profiles
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
class FloatingCoreTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var view: ScreenView? = null
    private val screen = object : Screen {
        override var ready = true
        override fun read() = view
        override fun tap(item: ScreenItem) = false
        override fun type(item: ScreenItem, text: String) = false
        override fun enter(item: ScreenItem) = false
        override suspend fun picture() = null
    }

    @Test fun `it floats over a chat, and never over private things`() = runBlocking {
        val settings = SettingsStore(FakePreferences())
        val around = FakeSurroundings(); val device = FakeDevice()
        val rules = FloatRules(testContext(), screen, settings, around, device, Profiles(testContext(), CurrentProfile(), FakeSecretBox(), FakeChatDao(), FakeMemoryDao(), { settings }, { error("not used") }))
        fun page(app: String, vararg items: ScreenItem, secret: Boolean = false) = ScreenView(app, app, items.toList(), hasSecret = secret)
        val chat = page("com.whatsapp", ScreenItem(1, "Dana"))
        view = chat; assertFalse("off by default", rules.mayShow())
        settings.update { it.copy(floatingCore = true, helperSkipped = setOf("com.diary")) }
        assertTrue(rules.mayShow())
        for ((what, bad) in listOf(
            "password" to page("com.whatsapp", secret = true), "login" to page("com.shop", ScreenItem(1, "Email", field = true), ScreenItem(2, "Sign in", clickable = true)),
            "bank" to page("com.leumi.leumiwallet"), "PayPal" to page("com.paypal.android.p2pmobile"), "private app" to page("com.diary"), "Ultron himself" to page(app.ultron.assistant.BuildConfig.APPLICATION_ID), "unknown" to null,
        )) { view = bad; assertFalse(what, rules.mayShow()) }
        view = chat
        around.busyNow = true; assertFalse("video or game", rules.mayShow()); around.busyNow = false
        device.locked = true; assertFalse("locked", rules.mayShow()); device.locked = false
        rules.hidden = true; assertFalse("thrown away", rules.mayShow()); rules.hidden = false
        assertTrue(rules.mayShow())
    }

    @Test fun `the boot-up show ends by itself in less than two seconds`() {
        var ended = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { app.ultron.assistant.ui.theme.UltronTheme { BootShow { ended++ } } }
        var time = 0
        for (stop in listOf(300, 700, 1_100, 1_400)) {
            compose.mainClock.advanceTimeBy((stop - time).toLong()); time = stop
            val root = compose.activity.window.decorView
            val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { root.draw(Canvas(picture)) }
            File("build/screens/boot-$stop.png").apply { parentFile?.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals(0, ended)
        compose.mainClock.advanceTimeBy(599); assertEquals(1, ended); assertTrue(BOOT_MILLIS < 2_000)
    }
}
