package app.ultron.assistant.ui.quick

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.R
import app.ultron.assistant.core.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Android builds the views of a notification itself, and refuses any class or method that it does not know there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
class PopupsTest {
    private val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun builder() = NotificationCompat.Builder(context, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Reminder").setContentText("Water the plants")

    @Test fun `Android can draw Ultron's own notifications, in both directions`() {
        assertNull("off by default", Popups.dress(builder(), context, "Reminder", "Water").build().contentView)
        val settings = SettingsStore(FakePreferences()); runBlocking { settings.update { it.copy(popupLook = true) } }
        Popups(settings, CoroutineScope(Dispatchers.Unconfined)).begin()
        val end = System.currentTimeMillis() + 10_000
        while (Popups.dress(builder(), context, "a", "b").build().contentView == null && System.currentTimeMillis() < end) Thread.sleep(20)
        for ((language, title, text) in listOf(Triple("en", "Reminder", "Dinner with the whole family of grandma Rachel in Haifa, and bring the salad"), Triple("he", "תזכורת", "ארוחת ערב עם כל המשפחה של סבתא רחל בחיפה, ולהביא את הסלט"))) {
            org.robolectric.RuntimeEnvironment.setQualifiers("+$language")
            val made = Popups.dress(builder(), context, title, text).build()
            assertEquals("Reminder", made.extras.getString("android.title"))
            val views = listOf("small" to made.contentView, "big" to made.bigContentView)
            for ((name, remote) in views) {
                assertNotNull(name, remote)
                val parent = FrameLayout(context)
                val view = remote.apply(context, parent)
                parent.addView(view); parent.layoutDirection = if (language == "he") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR; parent.setBackgroundColor(Color.WHITE)
                parent.measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); parent.layout(0, 0, 700, parent.measuredHeight)
                assertEquals(title, view.findViewById<TextView>(R.id.popup_title).text.toString()); assertTrue(parent.height > 40)
                val image = Bitmap.createBitmap(700, parent.height, Bitmap.Config.ARGB_8888); parent.draw(Canvas(image))
                File("build/screens/$language-popup-$name.png").apply { parentFile?.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }
}
