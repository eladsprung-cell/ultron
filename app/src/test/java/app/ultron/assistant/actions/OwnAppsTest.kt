package app.ultron.assistant.actions

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.os.Bundle
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.LinkVerb
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.phone.OwnApps
import app.ultron.assistant.core.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class OwnAppsTest {
    private val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    private val settings = SettingsStore(FakePreferences())
    private var songs: List<ScreenItem> = emptyList()
    private val tapped = mutableListOf<String>()
    private var playing = false
    private val screen = object : Screen by app.ultron.assistant.NoScreen() {
        override fun read() = ScreenView("my.songs", "Songs", songs)
        override fun tap(item: ScreenItem): Boolean { tapped += item.label; playing = true; return true }
    }
    private val registry = ActionRegistry(OwnAppActions(OwnApps(context, AppFinder(context)), settings, screen, context).also { it.stepMillis = 1; it.sound = { playing } }.actions.toSet(), FakeDevice())
    private val commands = CommandEngine()

    @Suppress("DEPRECATION")
    private fun install(id: String, title: String, verbs: List<String>, kind: String = "", names: String = "") {
        val packages = shadowOf(context.packageManager)
        fun found(part: String) = ResolveInfo().apply {
            nonLocalizedLabel = title
            activityInfo = ActivityInfo().apply {
                packageName = id; name = part; exported = true
                applicationInfo = ApplicationInfo().apply { packageName = id; nonLocalizedLabel = title }
                metaData = Bundle().apply { putString(OwnApps.KIND, kind); putString(OwnApps.NAMES, names) }
            }
        }
        packages.installPackage(PackageInfo().apply { packageName = id; applicationInfo = found("Main").activityInfo.applicationInfo })
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packages.addResolveInfoForIntent(launcher, found("Main"))
        packages.addResolveInfoForIntent(Intent(launcher).setPackage(id), found("Main"))
        verbs.forEach { verb -> packages.addResolveInfoForIntent(Intent(Intent.ACTION_VIEW, OwnApps.address(LinkVerb.valueOf(verb.uppercase()), null)), found("Link")) }
    }
    private fun say(text: String): ActionResult = runBlocking { commands.parse(text).single().let { registry.run(it.id, it.arguments, byUser = true) } }
    private fun sent(): Intent? = shadowOf(context).nextStartedActivity

    @Test fun `a song goes only to the app that was named`() {
        install("my.songs", "שירינוש", listOf("open", "play", "search"), "music", "Shirinush")
        install("my.free", "FreeMusicPlayer", listOf("play"), "music", "free music player")
        assertTrue(say("תנגן את שיר על בית בשירינוש") is ActionResult.Done)
        sent()!!.let { assertEquals("my.songs", it.`package`); assertEquals("play", it.data!!.host); assertEquals("שיר על בית", it.data!!.getQueryParameter("q")); assertEquals("1", it.data!!.getQueryParameter("v")) }
        assertTrue(say("תנגן בוהמיין רפסודי בשירינוש") is ActionResult.Done)
        assertEquals("בוהמיין רפסודי", sent()!!.data!!.getQueryParameter("q"))
        assertTrue(say("play Yellow & Blue=1 in FreeMusicPlayer") is ActionResult.Done)
        sent()!!.let { assertEquals("my.free", it.`package`); assertEquals("Yellow & Blue=1", it.data!!.getQueryParameter("q")) }
        assertTrue(say("search for love in FreeMusicPlayer") is ActionResult.NotUnderstood) // It does not support that.
        assertNull(sent())
    }

    @Test fun `when the app only shows the song, he taps it and says that it plays only when it does`() {
        install("my.songs", "Shirinush", listOf("play", "search"), "music")
        songs = listOf(ScreenItem(1, "yellow", field = true), ScreenItem(2, "Buy Yellow"), ScreenItem(3, "Yellow Submarine and other songs"), ScreenItem(4, "Yellow"))
        assertEquals("\"Yellow\" is playing in Shirinush.", (say("play Yellow in Shirinush") as ActionResult.Done).message!!.english)
        assertEquals(listOf("Yellow"), tapped)
        playing = false
        songs = listOf(ScreenItem(1, "Settings"))
        assertEquals("I asked Shirinush to play \"Yellow\".", (say("play Yellow in Shirinush") as ActionResult.Done).message!!.english)
        assertEquals(1, tapped.size)
    }

    @Test fun `two runner games ask which one, one starts at once, and none explains`() {
        assertTrue(say("open my runner game and start") is ActionResult.NotUnderstood)
        install("my.run", "Desert Run", listOf("start"), "runner")
        assertTrue(say("תפתח את משחק הריצה ותתחיל") is ActionResult.Done)
        assertEquals("start", sent()!!.data!!.host)
        install("my.rush", "City Rush", listOf("start"), "runner")
        val choice = say("open my runner game and start") as ActionResult.ChoiceRequired
        assertEquals(2, choice.pending.options.size)
        assertNull(sent())
        assertTrue(say("open Desert Run and start") is ActionResult.Done)
        assertEquals("my.run", sent()!!.`package`)
    }

    @Test fun `nothing is ever sent to The Vault, and the switch turns it off`() {
        install("my.thevault", "The Vault", listOf("open", "play", "search", "start"), "music")
        assertTrue(say("search for passwords in The Vault") is ActionResult.NotUnderstood)
        assertTrue(say("play secrets in The Vault") is ActionResult.NotUnderstood)
        assertNull(sent())
        install("my.free", "FreeMusicPlayer", listOf("play"))
        runBlocking { settings.update { it.copy(ownApps = false) } }
        assertTrue(say("play Yellow in FreeMusicPlayer") is ActionResult.NotUnderstood)
    }
}
