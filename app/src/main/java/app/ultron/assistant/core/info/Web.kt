package app.ultron.assistant.core.info

import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.schedule.Now
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Reads a public page. Nothing about the user is sent, except what is in the address itself. */
fun interface Web { suspend fun get(address: String): ByteArray }

class HttpWeb @Inject constructor() : Web {
    private val client by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }

    override suspend fun get(address: String): ByteArray = withContext(Dispatchers.IO) {
        // The app allows open addresses only for devices at home, never for web pages.
        if (!address.startsWith("https://")) throw IOException("Not encrypted")
        client.newCall(Request.Builder().url(address).header("User-Agent", "Mozilla/5.0 (Android) Ultron").build()).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
            val source = answer.body.source()
            // A page larger than this is not one of ours.
            if (source.request(LARGEST + 1)) throw IOException("Too large")
            source.readByteArray()
        }
    }

    private companion object { const val LARGEST = 4_000_000L }
}

/** [time] is when it was downloaded. [old] means that the internet did not answer and this is the last saved result. */
data class Fetched<T>(val value: T, val time: Long, val old: Boolean)

/** Downloads, and keeps the last good result of each address for the times without internet. */
@Singleton
class InfoCache @Inject constructor(@ApplicationContext context: Context, private val web: Web, private val device: DeviceState, private val now: Now) {
    private val folder = File(context.cacheDir, "info")

    /** Returns null when there is nothing at all, new or saved. [read] throws when the page is not what we expect. */
    suspend fun <T> load(address: String, freshMinutes: Int, read: (ByteArray) -> T): Fetched<T>? = withContext(Dispatchers.IO) {
        val file = File(folder, name(address))
        val saved = file.takeIf(File::exists)?.let { runCatching { Fetched(read(it.readBytes()), it.lastModified(), false) }.getOrNull() }
        if (saved != null && now.millis() - saved.time in 0..freshMinutes * 60_000L) return@withContext saved
        val bytes = if (device.isOnline()) runCatching { web.get(address) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() else null
        val fresh = bytes?.let { runCatching { read(it) }.getOrNull() }
        if (fresh != null) {
            folder.mkdirs()
            file.writeBytes(bytes)
            file.setLastModified(now.millis())
            Fetched(fresh, now.millis(), false)
        } else {
            saved?.copy(old = true)
        }
    }

    fun clear() { folder.deleteRecursively() }

    private fun name(address: String) = MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
}
