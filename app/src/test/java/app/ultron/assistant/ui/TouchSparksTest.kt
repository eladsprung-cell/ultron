package app.ultron.assistant.ui.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class)
class TouchSparksTest {
    @get:Rule val rule = createComposeRule()

    private fun left(): Int = rule.onNodeWithTag("page").captureToImage().toPixelMap().let { map -> (0 until map.width).sumOf { x -> (0 until map.height).count { y -> map[x, y] != Color.Black } } }

    /** On the phone the sparks stood still for good after quick touches: a finger came down exactly when the last spark ended. */
    @Test fun `no spark stays behind, however the touches come`() {
        rule.mainClock.autoAdvance = false
        rule.setContent { Box(Modifier.testTag("page").size(200.dp).touchSparks(true, Color.Red, Color.White).background(Color.Black)) }
        repeat(60) { i -> rule.onNodeWithTag("page").performTouchInput { down(Offset(100f, 100f)); up() }; rule.mainClock.advanceTimeBy(380L + i * 4) }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        assertEquals(0, left())
    }
}
