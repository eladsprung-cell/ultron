package app.ultron.assistant.core.hub

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.security.SecretBox
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class SceneStep(val device: String, val order: Order)
data class HubScene(val name: String, val steps: List<SceneStep>)
data class LocalDevice(val source: HubSource, val address: String)

data class HubConfig(
    val homeAssistant: String? = null,
    val local: List<LocalDevice> = emptyList(),
    val switcher: Boolean = false,
    val demo: Boolean = false,
    val tvs: List<Tv> = emptyList(),
    val nicknames: Map<String, String> = emptyMap(),
    val favourites: Set<String> = emptySet(),
    val scenes: List<HubScene> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().put("homeAssistant", homeAssistant).put("switcher", switcher).put("demo", demo)
        .put("local", JSONArray(local.map { JSONObject().put("source", it.source.name).put("address", it.address) }))
        .put("tvs", JSONArray(tvs.map { JSONObject().put("brand", it.brand.name).put("host", it.host).put("name", it.name).put("mac", it.mac) }))
        .put("nicknames", JSONObject(nicknames)).put("favourites", JSONArray(favourites))
        .put("scenes", JSONArray(scenes.map { scene ->
            JSONObject().put("name", scene.name).put("steps", JSONArray(scene.steps.map { JSONObject().put("device", it.device).put("feature", it.order.feature.name).put("value", it.order.value) }))
        }))

    companion object {
        fun from(json: JSONObject) = HubConfig(
            json.optString("homeAssistant").takeIf { it.isNotEmpty() && it != "null" },
            json.optJSONArray("local").items().mapNotNull { one -> source(one.optString("source"))?.let { LocalDevice(it, one.getString("address")) } },
            json.optBoolean("switcher"), json.optBoolean("demo"),
            json.optJSONArray("tvs").items().mapNotNull { one -> TvBrand.entries.find { it.name == one.optString("brand") }?.let { Tv(it, one.getString("host"), one.getString("name"), one.optString("mac").takeIf(String::isNotEmpty)) } },
            json.optJSONObject("nicknames")?.let { names -> names.keys().asSequence().associateWith(names::getString) }.orEmpty(),
            json.optJSONArray("favourites")?.let { all -> (0 until all.length()).map(all::getString).toSet() }.orEmpty(),
            json.optJSONArray("scenes").items().map { scene ->
                HubScene(scene.getString("name"), scene.optJSONArray("steps").items().mapNotNull { step ->
                    Feature.entries.find { it.name == step.optString("feature") }?.let { SceneStep(step.getString("device"), Order(it, step.getString("value"))) }
                })
            },
        )
        private fun source(name: String) = HubSource.entries.find { it.name == name }
    }
}

internal fun JSONArray?.items(): List<JSONObject> = this?.let { all -> (0 until all.length()).mapNotNull(all::optJSONObject) }.orEmpty()

/** What the user connected and named. Tokens are kept apart, encrypted with Android Keystore. */
@Singleton
class HubStore @Inject constructor(@ApplicationContext context: Context, private val box: SecretBox) {
    private val file = context.getSharedPreferences("hub", Context.MODE_PRIVATE)
    private val secrets = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(file.getString("config", null)?.let { runCatching { HubConfig.from(JSONObject(it)) }.getOrNull() } ?: HubConfig())
    val config: StateFlow<HubConfig> = mutable
    val now get() = mutable.value

    fun change(change: (HubConfig) -> HubConfig) {
        val new = change(mutable.value)
        file.edit { putString("config", new.toJson().toString()) }
        mutable.value = new
    }

    fun secret(name: String): String? = secrets.getString("hub_$name", null)?.let(box::open)
    fun keep(name: String, secret: String?) = secrets.edit(commit = true) { if (secret == null) remove("hub_$name") else putString("hub_$name", box.seal(secret)) }
}
