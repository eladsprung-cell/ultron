package app.ultron.assistant.core

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** On Android 13+ the system switches the language, so check what the system is given. */
@RunWith(RobolectricTestRunner::class)
class LanguageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `both codes for Hebrew find the Hebrew text on the newest Android`() {
        listOf("he", "iw").forEach { code ->
            val configuration = Configuration().apply { setLocale(Locale.forLanguageTag(code)) }
            val hebrew = context.createConfigurationContext(configuration)
            assertEquals("הגדרות", hebrew.getString(R.string.tab_settings))
        }
    }

    @Test fun `the app offers exactly Hebrew and English to the system`() {
        val codes = mutableSetOf<String?>()
        context.resources.getXml(R.xml.locale_config).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "locale") {
                    codes += xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                }
            }
        }
        assertEquals(setOf("en", "iw"), codes)
    }
}
