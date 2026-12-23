package app.ultron.assistant.ui.quick

import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.NotificationCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.Mood
import app.ultron.assistant.ui.core.Motion
import app.ultron.assistant.ui.core.portrait
import app.ultron.assistant.ui.theme.palette
import app.ultron.assistant.ui.theme.paletteOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps the look of Ultron's own notifications ready, because a notification cannot wait for the settings. Before the first unlock there is none, and they look normal. */
@Singleton
class Popups @Inject constructor(private val settings: SettingsStore, @param:MainScope private val scope: CoroutineScope) {
    private class Dress(val color: Int, val badge: Bitmap)

    fun begin() {
        scope.launch {
            settings.settings.map { set -> if (set.popupLook) (CoreTheme.read(set.coreLook)?.let { paletteOf(it.color) } ?: set.personality.palette).bright.toArgb() else null }.distinctUntilChanged()
                .collect { color -> now = color?.let { Dress(it, withContext(Dispatchers.Default) { badge() }) } }
        }
    }

    private fun badge(): Bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also { image ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image.asImageBitmap()), Size(SIDE.toFloat(), SIDE.toFloat())) { portrait(CoreState.SPEAKING, Mood(null, 0f), null, Motion().apply { pulse = 0.6f; level = 0.4f }, SIDE * 0.49f) }
    }

    companion object {
        private const val SIDE = 144
        /** Above this the letters need all the room, so Android's own layout stays. */
        private const val BIG_TEXT = 1.3f
        @Volatile private var now: Dress? = null

        /**
         * The core and its color. With [title] also Ultron's own layout, inside the frame that Android puts around every custom view since version 12.
         * Titles and texts stay set as usual, for screen readers, watches and the locked screen.
         */
        fun dress(builder: NotificationCompat.Builder, context: Context, title: CharSequence? = null, text: CharSequence? = null): NotificationCompat.Builder {
            val look = now ?: return builder
            builder.setColor(look.color)
            if (title == null || context.resources.configuration.fontScale > BIG_TEXT) return builder.setLargeIcon(look.badge)
            fun view(layout: Int) = RemoteViews(context.packageName, layout).apply {
                setImageViewBitmap(R.id.popup_core, look.badge)
                setTextViewText(R.id.popup_title, title)
                setTextViewText(R.id.popup_text, text ?: "")
                setViewVisibility(R.id.popup_text, if (text.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE)
                setInt(R.id.popup_line, "setBackgroundColor", look.color)
            }
            return builder.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomContentView(view(R.layout.popup)).setCustomBigContentView(view(R.layout.popup_big))
        }
    }
}
