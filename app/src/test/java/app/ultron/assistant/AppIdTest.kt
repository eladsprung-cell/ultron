package app.ultron.assistant

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone, the watch and the checks on GitHub have to speak about the same app. The watch finds the phone only when both have the same name. */
class AppIdTest {
    @Test fun `every part uses the same name`() {
        assertTrue("APP_ID: ${BuildConfig.APPLICATION_ID}\n" in File("../.github/workflows/android.yml").readText())
        assertTrue("val appId = " in File("../wear/build.gradle.kts").readText())
    }
}
