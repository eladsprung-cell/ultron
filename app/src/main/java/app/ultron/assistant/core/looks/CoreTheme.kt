package app.ultron.assistant.core.looks

import app.ultron.assistant.core.action.LocalizedText
import kotlin.math.pow
import org.json.JSONException
import org.json.JSONObject

/** How the rings around the ember are drawn. */
enum class CoreShape(val title: LocalizedText) {
    ARCS(LocalizedText("קשתות", "Arcs")), RING(LocalizedText("טבעת", "Ring")), DASHES(LocalizedText("מקטעים", "Dashes")), PETALS(LocalizedText("עלי כותרת", "Petals")), BLADES(LocalizedText("להבים", "Blades")),
    /** These take the place of the whole core. */
    VISOR(LocalizedText("צורה: משקף", "Form: visor")), ORBITS(LocalizedText("צורה: מסלולים", "Form: orbits")), WAVES(LocalizedText("צורה: גלי קול", "Form: sound waves"));
}

/** The five states, by the same names as CoreState on the screen. */
enum class LookState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

/** What is different in one state. Without a [color] it is the color of the theme. */
data class StateLook(val color: Int? = null, val glow: Float = 1f, val speed: Float = 1f)

/** A look for the core. Only numbers and names of shapes: there is nothing in it that could run. Colors are 0xRRGGBB. */
data class CoreTheme(
    val name: String = "", val shape: CoreShape = CoreShape.ARCS, val color: Int = 0xE5322D, val metal: Int = 0xC9CDD2, val glow: Float = 1f, val particles: Int = 0, val speed: Float = 1f, val states: Map<LookState, StateLook> = emptyMap(),
) {
    fun state(state: LookState) = states[state] ?: StateLook()

    fun write(): String = JSONObject().put("ultron_look", 1).put("name", name).put("shape", shape.name).put("color", hex(color)).put("metal", hex(metal)).put("glow", glow.toDouble()).put("particles", particles).put("speed", speed.toDouble())
        .put("states", JSONObject().also { all -> states.forEach { (state, look) -> all.put(state.name, JSONObject().put("glow", look.glow.toDouble()).put("speed", look.speed.toDouble()).also { one -> look.color?.let { one.put("color", hex(it)) } }) } }).toString()

    companion object {
        const val MOST_LETTERS = 10_000
        const val MOST_PARTICLES = 40
        private fun hex(color: Int) = "#%06X".format(java.util.Locale.ROOT, color and 0xFFFFFF)
        private fun color(text: String) = if (Regex("#[0-9A-Fa-f]{6}").matches(text)) text.drop(1).toInt(16) else null
        private fun JSONObject.part(name: String, from: Float, to: Float) = optDouble(name, 1.0).let { if (it.isNaN()) 1.0 else it }.toFloat().coerceIn(from, to)

        /** Null when it is no look. Every number is forced into its range, and everything that is not known is dropped. */
        fun read(text: String?): CoreTheme? {
            if (text.isNullOrBlank() || text.length > MOST_LETTERS) return null
            return try {
                val all = JSONObject(text)
                if (all.optInt("ultron_look") != 1) return null
                val states = all.optJSONObject("states")
                CoreTheme(
                    all.optString("name").filterNot(Char::isISOControl).trim().take(40), CoreShape.entries.find { it.name == all.optString("shape") } ?: CoreShape.ARCS,
                    color(all.optString("color")) ?: return null, color(all.optString("metal")) ?: 0xC9CDD2, all.part("glow", 0f, 2f), all.optInt("particles").coerceIn(0, MOST_PARTICLES), all.part("speed", 0.3f, 2.5f),
                    LookState.entries.mapNotNull { state -> states?.optJSONObject(state.name)?.let { state to StateLook(color(it.optString("color")), it.part("glow", 0f, 2f), it.part("speed", 0.3f, 2.5f)) } }.toMap(),
                )
            } catch (_: JSONException) { null }
        }
    }
}

/** Keeps every color readable, by the contrast rule of WCAG. */
object Readable {
    const val DARK = 0x0B0709
    const val WHITE = 0xF3F1F1
    private fun part(color: Int, shift: Int) = color shr shift and 0xFF
    fun light(color: Int): Double {
        fun one(shift: Int) = (part(color, shift) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * one(16) + 0.7152 * one(8) + 0.0722 * one(0)
    }
    fun contrast(a: Int, b: Int): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    fun mix(from: Int, to: Int, share: Float): Int = listOf(16, 8, 0).fold(0) { all, shift -> all or ((part(from, shift) + (part(to, shift) - part(from, shift)) * share).toInt().coerceIn(0, 255) shl shift) }
    private fun until(color: Int, to: Int, good: (Int) -> Boolean): Int = (0..20).map { mix(color, to, it / 20f) }.firstOrNull(good) ?: to
    /** Bright enough to be seen on the dark background. */
    fun bright(color: Int) = until(color, 0xFFFFFF) { contrast(it, DARK) >= 3.5 }
    /** For text and buttons. */
    fun soft(color: Int) = until(mix(color, 0xFFFFFF, 0.45f), 0xFFFFFF) { contrast(it, DARK) >= 8 }
    /** Dark enough for white text on it. */
    fun deep(color: Int) = until(mix(color, 0x000000, 0.5f), 0x000000) { contrast(it, WHITE) >= 7 }
}
