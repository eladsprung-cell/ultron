package app.ultron.assistant.core.control

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Counts requests to Gemini. Google starts a new day at midnight in California. */
@Singleton
class RequestCounter @Inject constructor(@ApplicationContext context: Context) {
    private val file = context.getSharedPreferences("requests", Context.MODE_PRIVATE)
    private fun day() = LocalDate.now(ZoneId.of("America/Los_Angeles")).toString()
    private fun stored() = if (file.getString("day", null) == day()) file.getInt("count", 0) else 0
    private val mutable = MutableStateFlow(stored())
    val today: StateFlow<Int> = mutable

    @Synchronized fun add() {
        val count = stored() + 1
        file.edit { putString("day", day()).putInt("count", count) }
        mutable.value = count
    }
}
