package app.ultron.assistant.core.brain

import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Google's Gemini API, using generateContent. That API keeps no conversation on the server, so the
 * phone decides what is sent each time.
 */
@Singleton
class GeminiBrain @Inject constructor(
    private val keys: ApiKeyStore,
    private val settings: SettingsStore,
    @param:Named("gemini") private val baseUrl: String,
    private val counter: RequestCounter,
) : Brain {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    override val ready get() = keys.hasKey.value

    override suspend fun test(key: String) {
        listModels(key)
    }

    override suspend fun models(): List<BrainModel> = listModels(key())

    override fun reply(
        request: BrainRequest,
        act: suspend (String, Map<String, Any>) -> String,
    ): Flow<BrainEvent> = flow {
        val key = key()
        var model = settings.current().model ?: chooseModel(key, emptySet())
        val unusable = mutableSetOf<String>()
        val contents = JSONArray(request.turns.map { content(if (it.fromUser) "user" else "model", *listOfNotNull(textPart(Secrets.hide(it.text)), it.picture?.let(::picturePart)).toTypedArray()) })

        var rounds = 0
        while (rounds < MAX_ROUNDS) {
            val answer = try {
                stream(key, model, body(request, contents))
            } catch (e: ModelUnusableException) {
                unusable += model
                val replacement = chooseModel(key, unusable)
                emit(BrainEvent.ModelChanged(model, replacement))
                model = replacement
                continue
            }
            rounds++
            if (answer.calls.isEmpty()) return@flow

            // Parts go back exactly as they came: they may carry a signature that Gemini checks.
            contents.put(content("model", *answer.parts.toTypedArray()))
            val results = answer.calls.map { call ->
                val report = act(call.getString("name"), arguments(call.optJSONObject("args")))
                JSONObject().put(
                    "functionResponse",
                    JSONObject()
                        .put("name", call.getString("name"))
                        .put("response", JSONObject().put("result", Secrets.hide(report)))
                        .apply { if (call.has("id")) put("id", call.getString("id")) },
                )
            }
            contents.put(content("user", *results.toTypedArray()))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun key() = keys.read() ?: throw BrainException(BrainError.NO_KEY)

    private suspend fun chooseModel(key: String, unusable: Set<String>): String {
        val model = listModels(key).firstOrNull { it.id !in unusable } ?: throw BrainException(BrainError.NO_MODEL)
        settings.update { it.copy(model = model.id) }
        return model.id
    }

    private suspend fun listModels(key: String): List<BrainModel> = withContext(Dispatchers.IO) {
        val found = mutableListOf<BrainModel>()
        var page = ""
        do {
            val suffix = if (page.isEmpty()) "" else "&pageToken=$page"
            val json = call(Request.Builder().url("$baseUrl/v1beta/models?pageSize=1000$suffix"), key) { response ->
                JSONObject(response.body.string())
            }
            val models = json.optJSONArray("models") ?: JSONArray()
            for (i in 0 until models.length()) {
                val model = models.getJSONObject(i)
                val methods = model.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                val id = model.getString("name").removePrefix("models/")
                if ("\"generateContent\"" in methods) found += BrainModel(id, model.optString("displayName", id))
            }
            page = json.optString("nextPageToken")
        } while (page.isNotEmpty())
        rankModels(found)
    }

    private class Answer(val parts: List<JSONObject>, val calls: List<JSONObject>)

    private suspend fun FlowCollector<BrainEvent>.stream(key: String, model: String, body: JSONObject): Answer {
        val request = Request.Builder()
            .url("$baseUrl/v1beta/models/$model:streamGenerateContent?alt=sse")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        counter.add()
        return call(request, key) { response ->
            val parts = mutableListOf<JSONObject>()
            val calls = mutableListOf<JSONObject>()
            var hasText = false
            var blocked = false
            val source = response.body.source()
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val chunk = JSONObject(line.removePrefix("data:"))
                chunk.optJSONObject("error")?.let { throw failure(it.optInt("code"), it) }
                if (chunk.optJSONObject("promptFeedback")?.has("blockReason") == true) blocked = true
                val candidate = chunk.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                if (candidate.optString("finishReason") in BLOCKED) blocked = true
                val received = candidate.optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (i in 0 until received.length()) {
                    val part = received.getJSONObject(i)
                    parts += part
                    part.optJSONObject("functionCall")?.let { calls += it }
                    val text = part.optString("text")
                    if (text.isNotEmpty() && !part.optBoolean("thought")) {
                        hasText = true
                        emit(BrainEvent.Text(text))
                    }
                }
            }
            if (blocked) throw BrainException(BrainError.BLOCKED)
            if (!hasText && calls.isEmpty()) throw BrainException(BrainError.EMPTY)
            Answer(parts, calls)
        }
    }

    /** Sends one request. Stopping the coroutine also stops the connection. */
    private suspend fun <T> call(request: Request.Builder, key: String, read: suspend (Response) -> T): T = coroutineScope {
        // The key goes in a header, never in the address, so that it cannot end up in a log.
        val call = try {
            client.newCall(request.header("x-goog-api-key", key).build())
        } catch (_: IllegalArgumentException) {
            throw BrainException(BrainError.WRONG_KEY) // Characters that no key contains.
        }
        // Reading blocks its thread, so another coroutine has to close the connection.
        val stopper = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw failure(response.code, errorBody(response))
                read(response)
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw BrainException(BrainError.OFFLINE, e)
        } catch (e: JSONException) {
            throw BrainException(BrainError.SERVER, e)
        } finally {
            stopper.cancel()
        }
    }

    private fun errorBody(response: Response): JSONObject? = try {
        JSONObject(response.body.string()).optJSONObject("error")
    } catch (_: JSONException) {
        null
    }

    private fun failure(code: Int, error: JSONObject?): Exception {
        val message = error?.optString("message").orEmpty()
        return when {
            "API_KEY_INVALID" in error.toString() || code == 401 -> BrainException(BrainError.WRONG_KEY)
            "location is not supported" in message -> BrainException(BrainError.REGION)
            code == 403 -> BrainException(BrainError.WRONG_KEY)
            code == 404 -> ModelUnusableException()
            // A limit of zero means that this model is not in the free tier at all.
            code == 429 && Regex("""limit: 0\b""").containsMatchIn(message) -> ModelUnusableException()
            code == 429 -> BrainException(BrainError.LIMIT)
            else -> BrainException(BrainError.SERVER)
        }
    }

    private class ModelUnusableException : Exception()

    private fun body(request: BrainRequest, contents: JSONArray) = JSONObject()
        .put("systemInstruction", JSONObject().put("parts", JSONArray().put(textPart(Secrets.hide(request.instructions)))))
        .put("contents", contents)
        .apply {
            if (request.actions.isNotEmpty()) {
                val functions = JSONArray(request.actions.map(::declaration))
                put("tools", JSONArray().put(JSONObject().put("functionDeclarations", functions)))
            }
        }

    private fun declaration(action: ActionDefinition) = JSONObject()
        .put("name", action.id)
        .put("description", action.description.english)
        .apply {
            if (action.parameters.isNotEmpty()) {
                val properties = JSONObject()
                action.parameters.forEach {
                    val type = when (it.type) {
                        ParameterType.TEXT -> "STRING"
                        ParameterType.NUMBER -> "NUMBER"
                        ParameterType.BOOLEAN -> "BOOLEAN"
                    }
                    properties.put(it.name, JSONObject().put("type", type).put("description", it.description.english))
                }
                val required = JSONArray(action.parameters.filter { it.required }.map { it.name })
                put(
                    "parameters",
                    JSONObject().put("type", "OBJECT").put("properties", properties).apply {
                        if (required.length() > 0) put("required", required)
                    },
                )
            }
        }

    private fun arguments(json: JSONObject?): Map<String, Any> =
        json?.keys()?.asSequence()?.filterNot(json::isNull)?.associateWith(json::get).orEmpty()

    private fun picturePart(jpeg: ByteArray) = JSONObject().put(
        "inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", java.util.Base64.getEncoder().encodeToString(jpeg)),
    )

    private fun textPart(text: String) = JSONObject().put("text", text)

    private fun content(role: String, vararg parts: JSONObject) =
        JSONObject().put("role", role).put("parts", JSONArray(parts.toList()))

    private companion object {
        /** Stops an AI that keeps asking for actions without answering. */
        const val MAX_ROUNDS = 5
        val BLOCKED = setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")
    }
}

/**
 * Chat models only, best default first: the newest stable Flash, then Flash-Lite, then previews.
 * Flash comes first because Google offers it in the free tier.
 */
internal fun rankModels(models: List<BrainModel>): List<BrainModel> {
    val format = Regex("""gemini-(\d+)(?:\.(\d+))?-(flash|flash-lite|pro)(-preview)?(?:-[\d-]+)?""")
    val families = listOf("flash", "flash-lite", "pro")
    return models.mapNotNull { model -> format.matchEntire(model.id)?.let { model to it.destructured } }
        .sortedWith(
            compareBy(
                { (_, id) -> id.component3() == "pro" },
                { (_, id) -> id.component4().isNotEmpty() },
                { (_, id) -> families.indexOf(id.component3()) },
                { (_, id) -> -id.component1().toInt() },
                { (_, id) -> -(id.component2().toIntOrNull() ?: 0) },
                { (model, _) -> model.id.length },
            ),
        )
        .map { it.first }
}
