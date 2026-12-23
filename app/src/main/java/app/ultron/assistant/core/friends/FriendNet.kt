package app.ultron.assistant.core.friends

import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject

/** One locked message on its way. [id] and [time] (in seconds) are the server's. */
data class Parcel(val id: String, val time: Long, val box: String, val body: String)

class TooManyMessages : IOException("limit")

/** The post office. It gets only boxes with random names and locked bytes. */
interface FriendNet {
    suspend fun put(box: String, body: String)
    /** What waits in the [boxes] since [since], which is the ID of a parcel or a time in seconds. */
    suspend fun fetch(boxes: List<String>, since: String): List<Parcel>
    /** Stays connected and hands over each parcel at once. Returns or throws when the connection ends. */
    suspend fun listen(boxes: List<String>, since: String, got: suspend (Parcel) -> Unit)
}

/** ntfy.sh: open source, free, without an account or a key. It keeps a message for up to 12 hours. */
class NtfyNet @Inject constructor(@param:Named("ntfy") private val server: String) : FriendNet {
    private val quick by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build() }
    /** The server sends a sign of life every 45 seconds. */
    private val patient by lazy { quick.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(100, TimeUnit.SECONDS).build() }

    private fun check(code: Int) { if (code == 429) throw TooManyMessages(); if (code !in 200..299) throw IOException("HTTP $code") }

    // The Firebase copy is off, so that only this server handles the message.
    override suspend fun put(box: String, body: String) = withContext(Dispatchers.IO) {
        quick.newCall(Request.Builder().url("$server/$box").header("Firebase", "no").post(body.toRequestBody()).build()).execute().use { check(it.code) }
    }

    override suspend fun fetch(boxes: List<String>, since: String): List<Parcel> = withContext(Dispatchers.IO) {
        quick.newCall(Request.Builder().url("$server/${boxes.joinToString(",")}/json?poll=1&since=$since").build()).execute().use { answer ->
            check(answer.code)
            buildList { while (size < MOST) add(read(answer.body.source().readUtf8Line() ?: break)) }.filterNotNull()
        }
    }

    override suspend fun listen(boxes: List<String>, since: String, got: suspend (Parcel) -> Unit) = withContext(Dispatchers.IO) {
        val call = patient.newCall(Request.Builder().url("$server/${boxes.joinToString(",")}/json?since=$since").build())
        // Reading blocks the thread, so ending the job has to close the connection.
        val closer = launch { try { awaitCancellation() } finally { call.cancel() } }
        try {
            call.execute().use { answer ->
                check(answer.code)
                while (true) { currentCoroutineContext().ensureActive(); read(answer.body.source().readUtf8Line() ?: break)?.let { got(it) } }
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive() // It was closed on purpose.
            throw e
        } finally { closer.cancel() }
    }

    internal companion object {
        const val MOST = 500
        fun read(line: String): Parcel? = try {
            JSONObject(line).takeIf { it.optString("event") == "message" }?.let { Parcel(it.getString("id"), it.getLong("time"), it.getString("topic"), it.optString("message")) }
        } catch (_: JSONException) { null }
    }
}
