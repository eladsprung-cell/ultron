package app.ultron.watch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DeviceParametersBuilders.SCREEN_SHAPE_ROUND
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.ProtoLayoutScope
import androidx.wear.protolayout.material3.materialScopeWithResources
import androidx.wear.tiles.renderer.TileRenderer
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The system draws the tile, with only the parts it knows. This draws it with the same library. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TileTest(private val language: String) {
    @Test fun the_tile_is_drawn() {
        RuntimeEnvironment.setQualifiers("$language-w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val device = DeviceParameters.Builder().setScreenWidthDp(192).setScreenHeightDp(192).setScreenDensity(2f).setScreenShape(SCREEN_SHAPE_ROUND).setFontScale(1f).build()
        val scope = ProtoLayoutScope()
        val layout = Layout.fromLayoutElement(materialScopeWithResources(context, scope, device, allowDynamicTheme = false, defaultColorScheme = TileColors) { coreTile(context) })
        val parent = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
        TileRenderer(context, { it.run() }) { }.inflateAsync(layout, scope.collectResources(), parent)
        repeat(50) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue("nothing was drawn", parent.childCount > 0)
        val side = View.MeasureSpec.makeMeasureSpec(384, View.MeasureSpec.EXACTLY)
        parent.measure(side, side); parent.layout(0, 0, 384, 384)
        val image = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888).also { parent.draw(Canvas(it)) }
        File("build/screens/$language-tile.png").apply { parentFile?.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The core is red. An image that is missing leaves a black hole.
        val middle = image.getPixel(192, 170)
        assertTrue("no core in the tile", Color.red(middle) > 120)
    }

    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun languages() = listOf("iw", "en") }
}
