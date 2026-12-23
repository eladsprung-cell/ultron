package app.ultron.assistant.core.looks

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** The two packs for WhatsApp. It does not allow still and moving stickers in one pack. */
enum class StickerPack(val id: String, val moving: Boolean) { STILL("ultron_still", false), MOVING("ultron_moving", true);
    val title get() = if (moving) "Ultron 1 - moving" else "Ultron 1"
}

/** The files that Ultron drew, and what WhatsApp asks about them. Its rules, read in the code that WhatsApp published: docs/STICKERS.md. */
object StickerFiles {
    const val SIDE = 512
    const val TRAY = "tray.png"
    /** Raised when the drawings change, so that WhatsApp reads them again. */
    const val VERSION = "1"
    fun folder(context: Context, pack: StickerPack) = File(File(context.filesDir, "stickers-$VERSION"), pack.id)
    /** Written last, so a pack that was stopped in the middle does not count. */
    private fun list(context: Context, pack: StickerPack) = File(folder(context, pack), "list.txt")
    /** The file name and the emoji of each sticker. */
    fun all(context: Context, pack: StickerPack): List<Pair<String, String>> = list(context, pack).takeIf(File::exists)?.readLines().orEmpty().mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
    fun finish(context: Context, pack: StickerPack, all: List<Pair<String, String>>) = list(context, pack).writeText(all.joinToString("\n") { "${it.first}\t${it.second}" })

    /** WhatsApp shows the pack and asks the user by itself. */
    fun add(pack: StickerPack, authority: String): Intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").putExtra("sticker_pack_id", pack.id).putExtra("sticker_pack_authority", authority).putExtra("sticker_pack_name", pack.title)
    fun authority(context: Context) = "${context.packageName}.stickers"
}

/** Only WhatsApp may read here (its own permission stands in the manifest), and only the drawn stickers. */
class StickerProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? {
        val context = context ?: return null
        val path = uri.pathSegments
        val packs = StickerPack.entries.filter { (path.size == 1 || it.id == path.getOrNull(1)) && StickerFiles.all(context, it).isNotEmpty() }
        return when (path.firstOrNull()) {
            "metadata" -> MatrixCursor(ABOUT).apply { packs.forEach { addRow(arrayOf<Any>(it.id, it.title, "Ultron 1", StickerFiles.TRAY, "", "", "", "", "", "", StickerFiles.VERSION, 0, if (it.moving) 1 else 0)) } }
            "stickers" -> MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji")).apply { packs.forEach { pack -> StickerFiles.all(context, pack).forEach { (file, emoji) -> addRow(arrayOf(file, emoji)) } } }
            else -> null
        }?.also { it.setNotificationUri(context.contentResolver, uri) }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val context = context ?: return null
        val (kind, id, name) = uri.pathSegments.takeIf { it.size == 3 } ?: return null
        val pack = StickerPack.entries.find { it.id == id } ?: return null
        // Only names from the list, so no path can lead out of the folder.
        if (kind != "stickers_asset" || mode != "r" || name != StickerFiles.TRAY && StickerFiles.all(context, pack).none { it.first == name }) return null
        val file = File(StickerFiles.folder(context, pack), name).takeIf(File::exists) ?: return null
        return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String? = when (uri.pathSegments.firstOrNull()) {
        "metadata" -> "vnd.android.cursor.${if (uri.pathSegments.size == 1) "dir" else "item"}/vnd.${uri.authority}.metadata"
        "stickers" -> "vnd.android.cursor.dir/vnd.${uri.authority}.stickers"
        "stickers_asset" -> if (uri.lastPathSegment == StickerFiles.TRAY) "image/png" else "image/webp"
        else -> null
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    private companion object {
        val ABOUT = arrayOf(
            "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon", "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website", "image_data_version", "whatsapp_will_not_cache_stickers", "animated_sticker_pack",
        )
    }
}
