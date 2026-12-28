package app.ultron.assistant.core.brain

import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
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
import kotlin.random.Random
import kotlinx.coroutines.delay
import app.ultron.assistant.core.ErrorLog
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
    internal var retryMillis = 1_000L
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        // A model that is silent this long is overloaded, and another one answers sooner.
        .readTimeout(SILENT_SECONDS, TimeUnit.SECONDS)
        .build()

    /** Models whose free limit is used up, and until when. Asking them again would only waste time. */
    private val resting = ConcurrentHashMap<String, Long>()
    private fun rests(key: String, model: String) = (resting["${key.hashCode()} $model"] ?: 0) > System.currentTimeMillis()
    /** Overloaded a moment ago. Others are asked first for a while. */
    private val busy = ConcurrentHashMap<String, Long>()
    private fun isBusy(model: String) = (busy[model] ?: 0) > System.currentTimeMillis()
    /** Models that refused to think less. */
    private val alwaysThinks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var known: Triple<String, Long, List<BrainModel>>? = null

    /** The list hardly ever changes, so it is not loaded again for every question. */
    private suspend fun knownModels(key: String): List<BrainModel> =
        known?.takeIf { it.first == key && System.currentTimeMillis() - it.second < 60 * 60_000 }?.third
            ?: listModels(key).also { known = Triple(key, System.currentTimeMillis(), it) }

    private suspend fun awake(key: String, instead: String) = otherModels(knownModels(key).filterNot { rests(key, it.id) || isBusy(it.id) }, instead)
    private suspend fun quickModel(key: String): String? = try { smallModel(knownModels(key).filterNot { rests(key, it.id) || isBusy(it.id) }) } catch (_: BrainException) { null }

    override val ready get() = keys.hasKey.value

    /** A new secure connection takes a few trips to the server. OkHttp keeps it open for five minutes, and the question uses it. */
    override fun prepare() {
        if (!ready) return
        client.newCall(Request.Builder().url(baseUrl).head().build()).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) = Unit
            override fun onResponse(call: okhttp3.Call, response: Response) = response.close()
        })
    }

    override suspend fun test(key: String) {
        listModels(key)
    }

    override suspend fun models(): List<BrainModel> = listModels(key())

    override fun reply(
        request: BrainRequest,
        act: suspend (String, Map<String, Any>) -> String,
    ): Flow<BrainEvent> = flow {
        val key = key()
        var model = (if (request.quick) quickModel(key) else null) ?: settings.current().model ?: chooseModel(key, emptySet())
        if (rests(key, model)) model = awake(key, model).firstOrNull() ?: throw BrainException(BrainError.LIMIT)
        else if (isBusy(model)) model = try { awake(key, model).firstOrNull() } catch (_: BrainException) { null } ?: model
        val unusable = mutableSetOf<String>()
        val contents = JSONArray(request.turns.map { content(if (it.fromUser) "user" else "model", *listOfNotNull(textPart(Secrets.hide(it.text)), it.picture?.let(::picturePart)).toTypedArray()) })

        var rounds = 0
        while (rounds < MAX_ROUNDS) {
            val answer = try {
                // A signature belongs to the model that wrote it, so in the middle of an answer the model stays.
                streamPatiently(key, model, body(request, contents), mayChange = rounds == 0) { model = it }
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

    /**
     * An overloaded model often stays so for minutes, so another one is asked at once, and the first one again only
     * at the end. Each model also has its own free limit. The change is for this answer only, and paid models are never tried.
     */
    private suspend fun FlowCollector<BrainEvent>.streamPatiently(key: String, model: String, body: JSONObject, mayChange: Boolean, changed: (String) -> Unit): Answer {
        var spoke = false
        val out = FlowCollector<BrainEvent> { spoke = true; emit(it) }
        val problem = try {
            return out.stream(key, model, body)
        } catch (e: BrainException) {
            if (spoke || e.error !in PASSING) throw e
            e
        }
        val others = if (!mayChange) emptyList() else try { awake(key, model) } catch (_: BrainException) { emptyList() }
        for (other in others) {
            try {
                return out.stream(key, other, body).also { changed(other) }
            } catch (e: BrainException) {
                if (spoke) throw e
            } catch (_: ModelUnusableException) {
                // Not for this key. The next one may be.
            }
        }
        if (problem.error != BrainError.SERVER) throw problem
        delay(retryMillis + Random.nextLong(retryMillis / 4 + 1))
        return out.stream(key, model, body)
    }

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

    private suspend fun FlowCollector<BrainEvent>.stream(key: String, model: String, body: JSONObject): Answer = try {
        streamOnce(key, model, body)
    } catch (e: BrainException) {
        // A model that does not know the setting. The same question without it.
        if (e.error != BrainError.REJECTED || !body.has("generationConfig") || model !in alwaysThinks) throw e
        streamOnce(key, model, body)
    }

    private suspend fun FlowCollector<BrainEvent>.streamOnce(key: String, model: String, body: JSONObject): Answer {
        // Gemini 3.8 Flash thinks at "medium" when nothing is asked for. Every current model has "low". Older ones may not know the setting.
        if (body.has(FAST)) if (thinks(model) && model !in alwaysThinks) body.put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW"))) else body.remove("generationConfig")
        val request = Request.Builder()
            .url("$baseUrl/v1beta/models/$model:streamGenerateContent?alt=sse")
            .post(JSONObject(body.toString()).apply { remove(FAST) }.toString().toRequestBody("application/json".toMediaType()))
        counter.add()
        return call(request, key, model) { response ->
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
                chunk.optJSONObject("error")?.let { throw failure(it.optInt("code"), it, key, model) }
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
    private suspend fun <T> call(request: Request.Builder, key: String, model: String? = null, read: suspend (Response) -> T): T = coroutineScope {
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
                if (!response.isSuccessful) throw failure(response.code, errorBody(response), key, model)
                read(response)
            }
        } catch (e: SocketTimeoutException) {
            currentCoroutineContext().ensureActive()
            ErrorLog.note("gemini too slow ${model.orEmpty()}")
            model?.let { busy[it] = System.currentTimeMillis() + BUSY_MILLIS }
            throw BrainException(if (model == null) BrainError.OFFLINE else BrainError.SERVER, e)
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

    /** Free limits are for each model. Those for a day start again at midnight in California. */
    private fun rest(key: String, model: String, error: JSONObject?): String {
        val details = error?.optJSONArray("details")?.let { all -> List(all.length()) { all.optJSONObject(it) } }.orEmpty().filterNotNull()
        val limits = details.mapNotNull { it.optJSONArray("violations") }.flatMap { all -> List(all.length()) { all.optJSONObject(it) } }.filterNotNull()
        val day = limits.firstOrNull { "PerDay" in it.optString("quotaId") }
        val seconds = details.firstNotNullOfOrNull { it.optString("retryDelay").removeSuffix("s").toDoubleOrNull() } ?: 60.0
        resting["${key.hashCode()} $model"] = if (day != null) LocalDate.now(CALIFORNIA).plusDays(1).atStartOfDay(CALIFORNIA).toInstant().toEpochMilli()
        else System.currentTimeMillis() + (seconds.coerceIn(1.0, 3_600.0) * 1_000).toLong()
        return (day ?: limits.firstOrNull())?.let { "${it.optString("quotaId").filter(Char::isLetter)} limit ${it.optString("quotaValue")}" }.orEmpty()
    }

    private fun failure(code: Int, error: JSONObject?, key: String, model: String?): Exception {
        val message = error?.optString("message").orEmpty()
        val limit = if (code == 429 && model != null) rest(key, model, error) else ""
        if (code == 400 && model != null && message.contains("thinking", ignoreCase = true)) alwaysThinks += model
        ErrorLog.note(if (limit.isNotEmpty()) "gemini 429 $model $limit" else "gemini $code ${error?.optString("status").orEmpty()} ${reason(message, key)}${if (code == 429) " $model" else ""}".trim())
        return when {
            "API_KEY_INVALID" in error.toString() || code == 401 -> BrainException(BrainError.WRONG_KEY)
            "location is not supported" in message -> BrainException(BrainError.REGION)
            code == 403 -> BrainException(BrainError.WRONG_KEY)
            code == 404 -> ModelUnusableException()
            // A limit of zero means that this model is not in the free tier at all.
            code == 429 && Regex("""limit: 0\b""").containsMatchIn(message) -> ModelUnusableException()
            code == 429 -> BrainException(BrainError.LIMIT)
            // The same request would be refused again, so this is a fault in Ultron and not a passing problem.
            code in 400..499 && code != 408 -> BrainException(BrainError.REJECTED)
            else -> BrainException(BrainError.SERVER).also { if (model != null) busy[model] = System.currentTimeMillis() + BUSY_MILLIS }
        }
    }

    private class ModelUnusableException : Exception()

    private fun body(request: BrainRequest, contents: JSONArray) = JSONObject()
        .put("systemInstruction", JSONObject().put("parts", JSONArray().put(textPart(Secrets.hide(request.instructions)))))
        .put("contents", contents)
        .apply {
            if (request.fast || request.quick) put(FAST, true)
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
        /** Only between the functions here. It is never sent. */
        const val FAST = "ultron_fast"
        fun thinks(model: String) = model.startsWith("gemini-") && !model.startsWith("gemini-1") && !model.startsWith("gemini-2")
        /** Stops an AI that keeps asking for actions without answering. */
        const val MAX_ROUNDS = 5
        const val SILENT_SECONDS = 20L
        const val BUSY_MILLIS = 3 * 60_000L
        val CALIFORNIA: ZoneId = ZoneId.of("America/Los_Angeles")
        val PASSING = setOf(BrainError.SERVER, BrainError.LIMIT)
        val BLOCKED = setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")
    }
}

/** What Google wrote, for "Send Feedback". It can quote the key, the project or the text that was sent, so those are cut out. */
internal fun reason(message: String, key: String) = message.replace(key, "•").replace(Regex("""api_key:\S+"""), "•").replace(Regex(""""[^"]*"?"""), "•").replace(Regex("""\d{5,}"""), "•")
    .replace(Regex("""\s+"""), " ").take(140)

private val MODEL_NAME = Regex("""gemini-(?:(\d+)(?:\.(\d+))?-)?(flash|flash-lite|hydrogen|helium|pro|neon|carbon)(-preview)?(?:-[\d-]+)?""")

/** Free of charge first. The last three are only for paying users. https://aistudio.google.com/docs/pricing */
private val FAMILIES = listOf("flash", "flash-lite", "hydrogen", "helium", "pro", "neon", "carbon")
private val PAID = setOf("pro", "neon", "carbon")
private fun family(id: String) = MODEL_NAME.matchEntire(id)?.groupValues?.get(3)

/** The small free model, for short summaries. */
internal fun smallModel(ranked: List<BrainModel>): String? = ranked.map { it.id }.firstOrNull { family(it) == "flash-lite" }

/** Up to two free models of other kinds, because models of one kind are often busy together. */
internal fun otherModels(ranked: List<BrainModel>, busy: String): List<String> {
    val free = ranked.map { it.id }.filter { it != busy && family(it) !in PAID }
    return (free.filter { family(it) != family(busy) }.distinctBy(::family) + free).distinct().take(2)
}

/** Chat models only, best default first: the newest stable Flash, then the other free ones, then previews, then paid ones. */
internal fun rankModels(models: List<BrainModel>): List<BrainModel> =
    models.mapNotNull { model -> MODEL_NAME.matchEntire(model.id)?.let { model to it.destructured } }
        .sortedWith(
            compareBy(
                { (_, id) -> id.component3() in PAID },
                { (_, id) -> id.component4().isNotEmpty() },
                { (_, id) -> FAMILIES.indexOf(id.component3()) },
                { (_, id) -> -(id.component1().toIntOrNull() ?: 0) },
                { (_, id) -> -(id.component2().toIntOrNull() ?: 0) },
                { (model, _) -> model.id.length },
            ),
        )
        .map { it.first }
