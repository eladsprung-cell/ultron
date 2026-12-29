package app.ultron.assistant.core.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun json(
        tag: String = "v0.2.0",
        name: String = "ultron-0.2.0.apk",
        url: String = "https://github.com/o/r/releases/download/v0.2.0/ultron-0.2.0.apk",
    ) = """{"tag_name":"$tag","assets":[{"name":"$name","size":10,"digest":"sha256:ab","browser_download_url":"$url"}]}"""

    private class FakeSource(val version: String, val failure: UpdateError? = null) : ReleaseSource {
        override suspend fun latest(): Release {
            failure?.let { throw UpdateException(it) }
            return Release(AppVersion.parse(version)!!, "https://github.com/x", 1, "ab")
        }

        override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) {
            failure?.let { throw UpdateException(it) }
            target.writeText("apk")
            onProgress(1f)
        }
    }

    @Test fun `versions compare by number, not by text`() {
        assertTrue(AppVersion.parse("v0.10.0")!! > AppVersion.parse("0.9.9")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertNull(AppVersion.parse("latest"))
        assertNull(AppVersion.parse("1.0"))
    }

    @Test fun `release is parsed`() {
        val release = parseRelease(json())
        assertEquals(AppVersion(0, 2, 0), release.version)
        assertEquals("ab", release.sha256)
    }

    @Test fun `unusable release is an error, not a crash`() {
        listOf("{}", "not json", json(tag = "nightly"), json(name = "notes.txt"), json(url = "http://evil.example/a.apk"))
            .forEach { bad ->
                val e = assertThrows(UpdateException::class.java) { parseRelease(bad) }
                assertEquals(UpdateError.SERVER, e.error)
            }
    }

    @Test fun `newer release is offered and can be downloaded`() = runTest {
        val repository = UpdateRepository(context, FakeSource("99.0.0"))
        repository.check()
        val available = repository.state.value as UpdateState.Available
        repository.download(available.release)
        val ready = repository.state.value as UpdateState.ReadyToInstall
        assertTrue(ready.apk.exists())
        assertEquals("content", repository.installIntent(ready.apk).data?.scheme)
    }

    @Test fun `older or same release is not offered`() = runTest {
        listOf("0.0.1", app.ultron.assistant.BuildConfig.VERSION_NAME).forEach {
            val repository = UpdateRepository(context, FakeSource(it))
            repository.check()
            assertEquals(UpdateState.UpToDate, repository.state.value)
        }
    }

    @Test fun `failure is reported with its reason`() = runTest {
        val repository = UpdateRepository(context, FakeSource("1.0.0", UpdateError.OFFLINE))
        repository.check()
        assertEquals(UpdateState.Failed(UpdateError.OFFLINE), repository.state.value)
    }

    @Test fun `every new version is announced once, with what is new`() = runTest {
        val phone = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(phone).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val shown = org.robolectric.Shadows.shadowOf(phone.getSystemService(android.app.NotificationManager::class.java))
        val settings = app.ultron.assistant.core.settings.SettingsStore(app.ultron.assistant.FakePreferences())
        val profiles = app.ultron.assistant.core.profile.Profiles(phone, app.ultron.assistant.core.profile.CurrentProfile(), app.ultron.assistant.FakeSecretBox(), app.ultron.assistant.FakeChatDao(), app.ultron.assistant.FakeMemoryDao(), { settings }, { error("not used") })
        var version = "99.0.0"
        val source = object : ReleaseSource {
            override suspend fun latest() = Release(AppVersion.parse(version)!!, "https://github.com/x", 1, "ab", "## עברית\n**חדש:** שלום\n\n## English\n**New:** hello\n")
            override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) = Unit
        }
        val repository = UpdateRepository(phone, source)
        val news = UpdateNews(phone, source, repository, settings, profiles, app.ultron.assistant.core.permission.PermissionManager(phone))
        settings.update { it.copy(extras = it.extras.copy(updateNews = false)) }
        assertEquals(false, news.look())
        settings.update { it.copy(extras = it.extras.copy(updateNews = true)) }
        assertTrue(news.look())
        val note = shown.allNotifications.single()
        assertTrue(note.extras.getCharSequence("android.title").toString().contains("99.0.0"))
        assertTrue(note.extras.getCharSequence("android.bigText").toString(), "hello" in note.extras.getCharSequence("android.bigText").toString())
        assertTrue("The page already offers it", repository.state.value is UpdateState.Available)
        assertEquals("Only once", false, news.look())
        version = "99.0.1"
        assertTrue("The next one again", news.look())
        version = app.ultron.assistant.BuildConfig.VERSION_NAME
        assertEquals("Nothing new", false, news.look())
        assertEquals("חדש: שלום", UpdateNews.whatsNew(source.latest().notes, hebrew = true))
        assertEquals("", UpdateNews.whatsNew("", hebrew = true))
    }
}
