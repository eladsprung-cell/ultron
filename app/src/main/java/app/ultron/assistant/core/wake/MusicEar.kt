package app.ultron.assistant.core.wake

/**
 * Hears the wake word over the phone's own music, with models that were trained for it. They miss fewer calls over
 * music, but songs wake them more easily, so they are loaded and used only while something plays.
 */
class MusicEar(private val phrases: List<WakePhrase>, private val sensitivity: Float, private val load: (WakePhrase) -> WakeModel) : AutoCloseable {
    private var models = emptyMap<WakeModel, WakeDecision>()

    /** Whether the phone plays something right now. */
    var playing = false
        set(value) {
            if (value == field) return
            field = value
            close()
            if (value) models = phrases.filter { it.withMusic != null }.map(load).associateWith { WakeDecision(WakeDecision.threshold(sensitivity, it.info.withMusic!!)) }
        }

    /** The phrase that was just said, or null. */
    fun woke(embeddings: FloatArray): WakePhrase? = models.filter { (model, decision) -> decision.add(model.score(embeddings)) }.keys.firstOrNull()?.info

    override fun close() {
        models.keys.forEach(WakeModel::close)
        models = emptyMap()
    }
}
