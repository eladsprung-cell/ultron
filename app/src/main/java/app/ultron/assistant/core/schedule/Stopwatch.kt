package app.ultron.assistant.core.schedule

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class StopwatchState(val startedAt: Long? = null, val before: Long = 0, val laps: List<Long> = emptyList()) {
    fun elapsed(now: Long) = before + if (startedAt == null) 0 else (now - startedAt).coerceAtLeast(0)
}

/** Saves only when it started, so it keeps counting with the app closed and after a restart. */
@Singleton
class Stopwatch @Inject constructor(@ApplicationContext context: Context, private val now: Now) {
    private val file = context.getSharedPreferences("stopwatch", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(
        StopwatchState(
            startedAt = file.getLong("started", 0).takeIf { it != 0L },
            before = file.getLong("before", 0),
            laps = file.getString("laps", "").orEmpty().split(',').mapNotNull(String::toLongOrNull),
        ),
    )
    val state: StateFlow<StopwatchState> = mutableState

    fun start() { if (state.value.startedAt == null) save(state.value.copy(startedAt = now.millis())) }
    fun stop() = save(state.value.copy(startedAt = null, before = elapsed()))
    fun reset() = save(StopwatchState())
    fun lap() = save(state.value.copy(laps = state.value.laps + elapsed()))
    fun elapsed() = state.value.elapsed(now.millis())

    private fun save(new: StopwatchState) {
        mutableState.value = new
        file.edit {
            putLong("started", new.startedAt ?: 0)
            putLong("before", new.before)
            putString("laps", new.laps.joinToString(","))
        }
    }
}
