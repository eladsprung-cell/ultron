package app.ultron.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.os.LocaleListCompat
import app.ultron.assistant.MainActivity
import app.ultron.assistant.R
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.update.AppVersion
import app.ultron.assistant.core.update.Release
import app.ultron.assistant.core.update.ReleaseSource
import app.ultron.assistant.di.UpdateModule
import app.ultron.assistant.ui.core.CoreState
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Runs the real app screens in both languages and saves pictures to app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], qualifiers = "w360dp-h780dp-xhdpi")
@HiltAndroidTest
@UninstallModules(UpdateModule::class)
class AppScreensTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @BindValue val source: ReleaseSource = object : ReleaseSource {
        override suspend fun latest() = Release(AppVersion(99, 0, 0), "https://github.com/x", 12_000_000, "ab")
        override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) = Unit
    }

    @After fun resetLanguage() = AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())

    private fun text(@StringRes id: Int, vararg arguments: Any) = compose.activity.getString(id, *arguments)

    private fun tap(@StringRes id: Int) {
        val node = compose.onNode(hasText(text(id)) and hasClickAction())
        runCatching { node.performScrollTo() } // The bottom bar does not scroll.
        node.performClick()
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun picture(name: String) {
        val view: View = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun switchTo(language: AppLanguage) {
        compose.mainClock.autoAdvance = false // The core animation never ends.
        compose.runOnUiThread { language.apply() }
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.activity.resources.configuration.locales[0].language in language.codes()
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun AppLanguage.codes() = if (this == AppLanguage.HEBREW) setOf("he", "iw") else setOf("en")

    private fun visitEverything(prefix: String) {
        listOf(
            R.string.tab_messages to R.string.soon_messages,
            R.string.tab_smart_hub to R.string.soon_smart_hub,
            R.string.tab_lists to R.string.soon_lists,
            R.string.tab_chat to R.string.soon_chat,
        ).forEach { (tab, body) ->
            tap(tab)
            compose.onNodeWithText(text(body)).assertIsDisplayed()
        }
        picture("$prefix-chat")

        tap(R.string.tab_settings)
        compose.onNodeWithText(text(R.string.language)).assertIsDisplayed()
        picture("$prefix-settings")

        listOf(
            Triple(R.string.permissions, R.string.permissions_intro, "permissions"),
            Triple(R.string.settings_guide, R.string.guide_intro, "guide"),
            Triple(R.string.settings_updates, R.string.update_download, "updates"),
            Triple(R.string.settings_core, R.string.core_preview_note, "core"),
        ).forEach { (link, expected, name) ->
            tap(link)
            compose.onNodeWithText(text(expected)).assertIsDisplayed()
            picture("$prefix-$name")
            if (link == R.string.settings_core) {
                CoreState.entries.forEach { tap(it.label); picture("$prefix-core-${it.name.lowercase()}") }
            }
            compose.onNodeWithContentDescription(text(R.string.back)).performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test fun `every screen works in English, left to right`() {
        switchTo(AppLanguage.ENGLISH)
        assertEquals(View.LAYOUT_DIRECTION_LTR, compose.activity.resources.configuration.layoutDirection)
        assertEquals("Settings", text(R.string.tab_settings))
        visitEverything("en")
    }

    @Test fun `every screen works in Hebrew, right to left`() {
        switchTo(AppLanguage.HEBREW)
        assertEquals(View.LAYOUT_DIRECTION_RTL, compose.activity.resources.configuration.layoutDirection)
        assertEquals("הגדרות", text(R.string.tab_settings))
        visitEverything("he")
    }

    @Test fun `switching language keeps the open screen`() {
        switchTo(AppLanguage.ENGLISH)
        tap(R.string.tab_settings)
        tap(R.string.language_hebrew)
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            text(R.string.language) == "שפה"
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("שפה").assertIsDisplayed()
        assertEquals(AppLanguage.HEBREW, AppLanguage.current())
    }
}
