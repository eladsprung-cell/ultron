package app.ultron.assistant.core.helper

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** What the helper measured today. Only numbers. */
data class HelperNumbers(val screens: Int = 0, val millis: Long = 0, val shown: Int = 0, val accepted: Int = 0, val automatic: Int = 0) {
    val average get() = if (screens == 0) 0L else millis / screens
}

/** What the helper keeps between restarts: numbers and names of apps. Never text from a screen. */
@Singleton
class HelperMemory @Inject constructor(@ApplicationContext context: Context) {
    private val file = context.getSharedPreferences("helper", Context.MODE_PRIVATE)
    // Google's free limit starts again at midnight in California.
    private fun day() = LocalDate.now(ZoneId.of("America/Los_Angeles")).toString()
    private fun stored() = if (file.getString("day", null) != day()) HelperNumbers() else HelperNumbers(file.getInt("screens", 0), file.getLong("millis", 0), file.getInt("shown", 0), file.getInt("accepted", 0), file.getInt("automatic", 0))
    val numbers = MutableStateFlow(stored())
    val pausedUntil = MutableStateFlow(file.getLong("paused", 0))

    @Synchronized fun count(change: (HelperNumbers) -> HelperNumbers) {
        val new = change(stored())
        file.edit { putString("day", day()).putInt("screens", new.screens).putLong("millis", new.millis).putInt("shown", new.shown).putInt("accepted", new.accepted).putInt("automatic", new.automatic) }
        numbers.value = new
    }
    fun automaticToday() = stored().automatic

    fun pause(until: Long) { file.edit { putLong("paused", until) }; pausedUntil.value = until }

    fun ignored(app: String, kind: OfferKind) = file.getInt("ignored $app $kind", 0)
    fun ignore(app: String, kind: OfferKind, by: Int = 1) = file.edit { putInt("ignored $app $kind", ignored(app, kind) + by) }
    fun liked(app: String, kind: OfferKind) = file.edit { remove("ignored $app $kind") }
    /** Offers that were stopped come back. */
    fun forgetHabits() = file.edit { file.all.keys.filter { it.startsWith("ignored ") }.forEach(::remove) }
}
