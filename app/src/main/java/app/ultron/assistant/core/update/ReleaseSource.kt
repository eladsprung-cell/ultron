package app.ultron.assistant.core.update

import app.ultron.assistant.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

data class Release(val version: AppVersion, val apkUrl: String, val sizeBytes: Long, val sha256: String, val notes: String = "")

enum class UpdateError { OFFLINE, NO_RELEASE, RATE_LIMIT, SERVER, DAMAGED_FILE }

class UpdateException(val error: UpdateError, cause: Throwable? = null) : Exception(error.name, cause)

interface ReleaseSource {
    suspend fun latest(): Release
    suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit)
}

/** Reads the public releases repository. It needs no token, so there is none in the app. */
class GitHubReleaseSource @Inject constructor() : ReleaseSource {

    override suspend fun latest(): Release = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/${BuildConfig.RELEASES_REPO}/releases/latest"
        network {
            val connection = open(url)
            try {
                when (connection.responseCode) {
                    200 -> parseRelease(connection.inputStream.bufferedReader().use { it.readText() })
                    404 -> throw UpdateException(UpdateError.NO_RELEASE)
                    403, 429 -> throw UpdateException(UpdateError.RATE_LIMIT)
                    else -> throw UpdateException(UpdateError.SERVER)
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val digest = MessageDigest.getInstance("SHA-256")
            network {
                val connection = open(release.apkUrl)
                try {
                    if (connection.responseCode != 200) throw UpdateException(UpdateError.SERVER)
                    connection.inputStream.use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                digest.update(buffer, 0, count)
                                total += count
                                onProgress((total.toFloat() / release.sizeBytes).coerceIn(0f, 1f))
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != release.sha256) {
                target.delete()
                throw UpdateException(UpdateError.DAMAGED_FILE)
            }
        }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "Ultron-Android")
    }

    private inline fun <T> network(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw UpdateException(UpdateError.OFFLINE, e)
    }
}

internal fun parseRelease(json: String): Release = try {
    val release = JSONObject(json)
    val assets = release.getJSONArray("assets")
    val apk = (0 until assets.length()).map(assets::getJSONObject)
        .single { it.getString("name").endsWith(".apk") }
    Release(
        version = requireNotNull(AppVersion.parse(release.getString("tag_name"))),
        apkUrl = apk.getString("browser_download_url").also { require(it.startsWith("https://github.com/")) },
        sizeBytes = apk.getLong("size").also { require(it > 0) },
        sha256 = apk.getString("digest").also { require(it.startsWith("sha256:")) }.removePrefix("sha256:"),
        notes = release.optString("body"),
    )
} catch (e: JSONException) {
    throw UpdateException(UpdateError.SERVER, e)
} catch (e: IllegalArgumentException) {
    throw UpdateException(UpdateError.SERVER, e)
} catch (e: NoSuchElementException) {
    throw UpdateException(UpdateError.SERVER, e)
}
