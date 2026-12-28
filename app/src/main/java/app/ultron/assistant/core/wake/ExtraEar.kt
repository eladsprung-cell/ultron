package app.ultron.assistant.core.wake

/**
 * Hears the wake word through something loud, with models that were trained for it. They miss fewer calls there, but wake
 * more easily by mistake, so they are loaded and used only while it lasts. One listens during the phone's own music, and one in steady
 * noise, such as a shower.
 */
class ExtraEar(private val phrases: List<WakePhrase>, private val limit: (WakePhrase) -> Float?, private val load: (WakePhrase) -> WakeModel) : AutoCloseable {
    private var models = emptyMap<WakeModel, WakeDecision>()

    /** Whether it is needed right now. */
    var needed = false
        set(value) {
            if (value == field) return
            field = value
            close()
            if (value) models = phrases.filter { limit(it) != null }.map(load).associateWith { WakeDecision(limit(it.info)!!) }
        }

    /** The phrase that was just said, or null. */
    fun woke(embeddings: FloatArray): WakePhrase? = models.filter { (model, decision) -> decision.add(model.score(embeddings)) }.keys.firstOrNull()?.info

    override fun close() {
        models.keys.forEach(WakeModel::close)
        models = emptyMap()
    }
}

/** Decides that the room is noisy, or quiet again. Asked once a second. One loud word or a door is not noise: it has to go on. */
class SteadyNoise {
    private var loud = 0
    var on = false
        private set
    /** How loud the room is, once that is known for sure. */
    var level = 0f
        private set
    private val last = ArrayDeque<Float>()

    fun add(floor: Float): Boolean {
        if (floor == 0f) return on // Nothing was heard since the last start.
        last += floor
        if (last.size > SECONDS) last.removeFirst()
        // The quietest of the last seconds. Between words it is quiet, and in a shower it never is.
        level = if (last.size == SECONDS) last.min() else 0f
        on = if (on) level >= LOUD / 2 else level >= LOUD
        return on
    }

    companion object {
        const val SECONDS = 4
        /** About 60 decibels, by the 2,500 for 90 decibels that Android asks of phones. */
        const val LOUD = 80f
    }
}
