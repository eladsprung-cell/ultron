package app.ultron.assistant.ui.stickers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.ultron.assistant.core.look.Feeling
import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.MovingWebp
import app.ultron.assistant.core.looks.StickerFiles
import app.ultron.assistant.core.looks.StickerPack
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.Mood
import app.ultron.assistant.ui.core.Motion
import app.ultron.assistant.ui.core.portrait
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One sticker: a state of the core, a feeling or a form, and what it says. Everything is Ultron's own drawing. */
internal enum class Sticker(val hebrew: String, val english: String, val emoji: String, val state: CoreState, val feeling: Feeling? = null, val form: CoreShape? = null, val party: Boolean = false) {
    GREAT("מעולה!", "Great!", "😀", CoreState.IDLE, Feeling.HAPPY),
    PROUD("יש!", "Nailed it!", "🏆", CoreState.IDLE, Feeling.PROUD),
    THINKING("רגע, חושב", "Thinking...", "🤔", CoreState.THINKING, Feeling.FOCUSED),
    WHAT("מה?", "What?", "😕", CoreState.IDLE, Feeling.CONFUSED),
    NIGHT("לילה טוב", "Good night", "😴", CoreState.IDLE, Feeling.SLEEPY),
    MORNING("בוקר טוב", "Good morning", "☀️", CoreState.SPEAKING),
    OOPS("אופס", "Oops", "😬", CoreState.ERROR),
    LISTENING("אני מקשיב", "I'm listening", "👂", CoreState.LISTENING),
    HELLO("שלום!", "Hello!", "👋", CoreState.SPEAKING, form = CoreShape.VISOR),
    COMING("בדרך!", "On my way!", "🚀", CoreState.THINKING, form = CoreShape.ORBITS),
    THANKS("תודה!", "Thanks!", "🙏", CoreState.SPEAKING, form = CoreShape.WAVES),
    CONGRATS("מזל טוב!", "Congrats!", "🎉", CoreState.SPEAKING, party = true),
}

internal object StickerArt {
    const val FRAMES = 14
    const val FRAME_MILLIS = 90
    private const val STILL_BYTES = 100 * 1024
    private const val MOVING_BYTES = 500 * 1024
    private const val SIDE = StickerFiles.SIDE

    /** [now] goes from 0 to 1 and ends where it began. */
    fun picture(one: Sticker, hebrew: Boolean, now: Float, side: Int = SIDE): Bitmap {
        val picture = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val wave = (1 - kotlin.math.cos(now * 2 * PI).toFloat()) / 2
        val motion = Motion().apply { turn = now; beat = now; pulse = wave; level = if (one.state == CoreState.SPEAKING || one.state == CoreState.LISTENING) 0.25f + 0.6f * wave else 0f; if (one.party) party = 1f - (0.15f + 0.75f * now) }
        val mood = Mood(one.feeling, 1f)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture.asImageBitmap()), Size(side.toFloat(), side.toFloat())) {
            val lean = if (one.feeling == Feeling.CONFUSED) sin(now * 2 * PI).toFloat() * side * 0.02f else 0f
            translate(lean, -side * 0.09f) { portrait(one.state, mood, one.form, motion, side * 0.40f) }
        }
        caption(android.graphics.Canvas(picture), if (hebrew) one.hebrew else one.english, side)
        return picture
    }

    /** White around the letters, so that they are read on every chat background. */
    private fun caption(canvas: android.graphics.Canvas, text: String, side: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = side * 0.15f; strokeJoin = Paint.Join.ROUND }
        while (paint.measureText(text) > side * 0.88f) paint.textSize *= 0.94f
        val y = side * 0.94f
        paint.style = Paint.Style.STROKE; paint.strokeWidth = side * 0.045f; paint.color = 0xFFFFFFFF.toInt(); canvas.drawText(text, side / 2f, y, paint)
        paint.style = Paint.Style.FILL; paint.color = 0xFF8E1118.toInt(); canvas.drawText(text, side / 2f, y, paint)
    }

    @Suppress("DEPRECATION") // Android 11 and newer have WEBP_LOSSY, and Ultron needs 12.
    private fun Bitmap.webp(quality: Int) = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, it) }.toByteArray()

    /** Smaller until WhatsApp takes it. Null when even the smallest is too big. */
    private fun fitted(most: Int, make: (Int) -> ByteArray?): ByteArray? = listOf(80, 60, 40, 25, 12).firstNotNullOfOrNull { quality -> make(quality)?.takeIf { it.size < most } }

    /** Draws a whole pack into Ultron's own files. False when the phone has no room. */
    suspend fun make(context: Context, pack: StickerPack, progress: (Float) -> Unit): Boolean = withContext(Dispatchers.Default) {
        val folder = StickerFiles.folder(context, pack)
        try {
            folder.mkdirs()
            val done = mutableListOf<Pair<String, String>>()
            val all = Sticker.entries.flatMap { one -> listOf(one to true, one to false) }
            all.forEachIndexed { i, (one, hebrew) ->
                ensureActive()
                val file = "${one.name.lowercase()}_${if (hebrew) "he" else "en"}.webp"
                val data = if (!pack.moving) picture(one, hebrew, 0.3f).let { image -> fitted(STILL_BYTES) { image.webp(it) }.also { image.recycle() } } else {
                    val images = List(FRAMES) { ensureActive(); picture(one, hebrew, it / FRAMES.toFloat()) }
                    fitted(MOVING_BYTES) { quality -> ensureActive(); MovingWebp.join(images.map { it.webp(quality) }, SIDE, FRAME_MILLIS) }.also { images.forEach(Bitmap::recycle) }
                }
                if (data != null) { File(folder, file).writeBytes(data); done += file to one.emoji }
                progress((i + 1f) / all.size)
            }
            // The small picture of the pack: at most 50 KB.
            val icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(icon.asImageBitmap()), Size(96f, 96f)) { portrait(CoreState.IDLE, Mood(null, 0f), null, Motion().apply { pulse = 0.6f }, 46f) }
            File(folder, StickerFiles.TRAY).outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (done.size < 3) return@withContext false
            StickerFiles.finish(context, pack, done)
            true
        } catch (_: java.io.IOException) { false }
    }
}
