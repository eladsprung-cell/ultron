package app.ultron.assistant.core.look

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

interface PictureReader {
    /** A small upright JPEG of what the camera saved, or null when it cannot be opened. */
    suspend fun load(uri: Uri): ByteArray?
    /** Text in Latin letters, line by line. Empty when nothing was read clearly. ML Kit cannot read Hebrew. */
    suspend fun text(picture: ByteArray): String
}

/** ML Kit's text recognition. It is free, comes inside the app, and works without internet. */
@Singleton
class PhonePictureReader @Inject constructor(@param:ApplicationContext private val context: Context) : PictureReader {
    private val engine by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun load(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            // ImageDecoder also turns the picture the right way up.
            val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val scale = LONGEST.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }.getOrNull()
    }

    override suspend fun text(picture: ByteArray): String = withContext(Dispatchers.Default) {
        val bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.size) ?: return@withContext ""
        suspendCancellableCoroutine<Text?> { waiting ->
            engine.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { if (waiting.isActive) waiting.resume(if (it.isSuccessful) it.result else null) }
        }?.let(::rows).orEmpty()
    }

    /** On a bill, the dish and its price are two lines beside each other. */
    private fun rows(text: Text): String {
        val lines = text.textBlocks.flatMap { it.lines }.filter { it.confidence >= CLEAR && it.boundingBox != null }.sortedBy { it.boundingBox!!.centerY() }
        val rows = mutableListOf<MutableList<Text.Line>>()
        lines.forEach { line ->
            val box = line.boundingBox!!
            val row = rows.lastOrNull()?.takeIf { kotlin.math.abs(it[0].boundingBox!!.centerY() - box.centerY()) < box.height() * 0.6 }
            if (row != null) row += line else rows += mutableListOf(line)
        }
        return rows.joinToString("\n") { row -> row.sortedBy { it.boundingBox!!.left }.joinToString(" ") { it.text } }
    }

    private companion object {
        const val LONGEST = 1600
        /** Letters it does not know come back as nonsense with a low confidence. */
        const val CLEAR = 0.6f
    }
}
