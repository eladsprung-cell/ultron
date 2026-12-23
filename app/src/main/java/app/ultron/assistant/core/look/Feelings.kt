package app.ultron.assistant.core.look

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the core shows for a moment. A later one in this list is stronger. */
enum class Feeling(val millis: Long) { SLEEPY(0), FOCUSED(0), HAPPY(2_600), CONFUSED(3_200), PROUD(5_000) }

/** [at] makes two equal feelings in a row two events. */
data class Felt(val feeling: Feeling, val at: Long)

/** Only real events call [show]: a command that worked, a sentence that was not understood, a new level or a streak. */
object Feelings {
    private val mutable = MutableStateFlow<Felt?>(null)
    val now: StateFlow<Felt?> = mutable
    fun show(feeling: Feeling) {
        val time = System.currentTimeMillis()
        val old = mutable.value
        // Pride is not wiped away by the small joy of the same command.
        if (old != null && old.feeling > feeling && time - old.at < old.feeling.millis) return
        mutable.value = Felt(feeling, time)
    }
}
