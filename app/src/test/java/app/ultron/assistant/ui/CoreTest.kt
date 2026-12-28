package app.ultron.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.MindSphere
import app.ultron.assistant.ui.core.Motion
import app.ultron.assistant.ui.core.UltronCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h360dp-xhdpi", application = android.app.Application::class)
class CoreTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `every state of the core has its own picture`() {
        compose.mainClock.autoAdvance = false
        var state by mutableStateOf(CoreState.IDLE)
        compose.setContent { Box(Modifier.background(Color(0xFF0A0708))) { UltronCore(state, size = 340.dp) } }
        val seen = CoreState.entries.map { now ->
            state = now
            compose.mainClock.advanceTimeBy(1_700)
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { view.draw(Canvas(bitmap)) }
            File("build/screens/core-${now.name.lowercase()}.png").apply { parentFile?.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
            pixels.contentHashCode()
        }
        assertEquals(CoreState.entries.size, seen.toSet().size)
    }

    @Test fun `every point has links and no link is there twice`() {
        val pairs = MindSphere.links.toList().chunked(2)
        assertEquals(pairs.size, pairs.toSet().size)
        assertEquals((0 until MindSphere.POINTS).toSet(), pairs.flatten().toSet())
        assertTrue("${pairs.size} links", pairs.size < 180)
    }

    @Test fun `one state flows into the next`() {
        val motion = Motion()
        motion.step(16, CoreState.THINKING, 1f, 0f)
        assertTrue(motion.think in 0.01f..0.2f)
        repeat(100) { motion.step(16, CoreState.THINKING, 1f, 0f) }
        assertTrue(motion.think > 0.95f)
        repeat(100) { motion.step(16, CoreState.ERROR, 1f, 0f) }
        assertTrue(motion.think < 0.05f && motion.broken > 0.95f)
    }
}
