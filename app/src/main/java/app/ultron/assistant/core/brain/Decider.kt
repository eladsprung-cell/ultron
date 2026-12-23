package app.ultron.assistant.core.brain

import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.core.security.ApiKeyStore
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A closed question. Without [options] it is a yes or no question. */
data class Decision(val question: String, val options: Map<String, String> = emptyMap())

/** [choice] is one of the options. [yes] is how likely "yes" is. [sure] goes from 0 to 1. */
data class Decided(val choice: String = "", val yes: Double = 0.0, val sure: Double = 0.0)

/** An AI that can only choose and never writes, so a screen cannot talk it into writing something. */
interface Decider {
    /** Null when it cannot be asked now. Then the normal AI is asked instead. */
    suspend fun decide(input: String, questions: Map<String, Decision>, picture: ByteArray? = null): Map<String, Decided>?
}

object NoDecider : Decider {
    override suspend fun decide(input: String, questions: Map<String, Decision>, picture: ByteArray?) = null
}

/** Google's Decisions API. https://aistudio.google.com/docs/decisions-api */
@Singleton
class GeminiDecider @Inject constructor(
    private val keys: ApiKeyStore,
    @param:Named("gemini") private val baseUrl: String,
    private val counter: RequestCounter,
) : Decider {
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    @Volatile private var restsUntil = 0L

    override suspend fun decide(input: String, questions: Map<String, Decision>, picture: ByteArray?): Map<String, Decided>? = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() < restsUntil) return@withContext null
        val key = keys.read() ?: return@withContext null
        val request = try {
            Request.Builder().url("$baseUrl/v1beta/decisions").header("x-goog-api-key", key)
                .post(body(input, questions, picture).toString().toRequestBody("application/json".toMediaType())).build()
        } catch (_: IllegalArgumentException) {
            return@withContext null // Characters that no key contains.
        }
        counter.add()
        val call = client.newCall(request)
        coroutineScope {
            val stopper = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
            try {
                call.execute().use { response ->
                    val text = response.body.string()
                    if (response.isSuccessful) read(JSONObject(text), questions) else { rest(response.code, text, key); null }
                }
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                null
            } catch (e: JSONException) {
                ErrorLog.note("decision", e)
                null
            } finally {
                stopper.cancel()
            }
        }
    }

    private fun body(input: String, questions: Map<String, Decision>, picture: ByteArray?): JSONObject {
        val parts = JSONArray().put(JSONObject().put("type", "text").put("text", Secrets.hide(input)))
        picture?.let { parts.put(JSONObject().put("type", "image").put("data", Base64.getEncoder().encodeToString(it)).put("mime_type", "image/jpeg").put("resolution", "medium")) }
        val asked = JSONObject()
        questions.forEach { (name, decision) ->
            val question = JSONObject().put("type", if (decision.options.isEmpty()) "noul" else "choice").put("instructions", Secrets.hide(decision.question))
            if (decision.options.isNotEmpty()) question.put("criteria", JSONObject().apply { decision.options.forEach { (option, about) -> put(option, Secrets.hide(about)) } })
            asked.put(name, question)
        }
        return JSONObject().put("model", MODEL).put("input", parts).put("questions", asked)
    }

    private fun read(json: JSONObject, questions: Map<String, Decision>): Map<String, Decided> {
        val answers = json.getJSONObject("answers")
        return questions.keys.mapNotNull { name ->
            val answer = answers.optJSONObject(name) ?: return@mapNotNull null
            val choice = answer.optString("choice")
            // Only what was offered counts.
            if (questions.getValue(name).options.isNotEmpty() && choice !in questions.getValue(name).options) return@mapNotNull null
            name to Decided(choice, answer.optDouble("noul", 0.0), answer.optDouble("confidence", 0.0))
        }.toMap()
    }

    /** After a refusal the normal AI does the work for a while. */
    private fun rest(code: Int, text: String, key: String) {
        val error = try { JSONObject(text).optJSONObject("error") } catch (_: JSONException) { null }
        ErrorLog.note("decision $code ${error?.optString("status").orEmpty()} ${reason(error?.optString("message").orEmpty(), key)}".trim())
        val now = System.currentTimeMillis()
        restsUntil = when {
            code == 429 && "PerDay" in text -> LocalDate.now(CALIFORNIA).plusDays(1).atStartOfDay(CALIFORNIA).toInstant().toEpochMilli()
            code == 429 -> now + 60_000
            // The same key would be refused again, or this model is gone.
            code in 400..499 -> now + 60 * 60_000
            else -> now + 10_000
        }
    }

    private companion object {
        const val MODEL = "gemini-decision-2"
        val CALIFORNIA: ZoneId = ZoneId.of("America/Los_Angeles")
    }
}
