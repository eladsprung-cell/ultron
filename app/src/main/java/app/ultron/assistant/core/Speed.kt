package app.ultron.assistant.core

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.util.Locale

/**
 * Real measurements from this phone, for "Send Feedback". Only lengths of time and battery levels are
 * kept, never what was said. They stay on the phone unless the user copies and sends them.
 */
object Speed {
    enum class Kind(val label: String) {
        START("App start to first screen"), WAKE("Wake word to listening"), HEARD("Last word to action"), COMMAND("Command to its answer"), CLOUD("Question to first word, Gemini"), PHONE("Question to first word, phone model"),
    }

    private var file: SharedPreferences? = null
    private const val KEPT = 9
    private var woke = 0L

    fun start(context: Context) { file = context.getSharedPreferences("speed", Context.MODE_PRIVATE) }

    fun note(kind: Kind, millis: Long) {
        val file = file ?: return
        file.edit().putString(kind.name, (times(kind) + millis).takeLast(KEPT).joinToString(",")).apply()
    }

    private fun times(kind: Kind): List<Long> = file?.getString(kind.name, null)?.split(',')?.mapNotNull(String::toLongOrNull).orEmpty()

    fun wakeHeard() { woke = SystemClock.elapsedRealtime() }
    fun listeningStarted() {
        if (woke > 0) note(Kind.WAKE, SystemClock.elapsedRealtime() - woke)
        woke = 0
    }

    // ---- the battery, while the wake word runs and nothing charges

    private var fromTime = 0L
    private var fromLevel = 0

    fun battery(level: Int, charging: Boolean, now: Long = SystemClock.elapsedRealtime()) {
        if (charging || fromTime == 0L || level > fromLevel) { fromTime = if (charging) 0 else now; fromLevel = level; return }
        val hours = (now - fromTime) / 3_600_000.0
        // Kept only from half an hour on. A shorter time says nothing.
        if (hours >= 0.5) file?.edit()?.putString("BATTERY", String.format(Locale.ROOT, "%.1f hours, %d%% to %d%%", hours, fromLevel, level))?.apply()
    }

    /** The current of the whole phone with a still core and with a moving one. Phones use different units, so only the difference is kept. */
    fun core(still: Double, moving: Double) {
        if (still > 0) file?.edit()?.putString("CORE", String.format(Locale.ROOT, "%+.0f%%", (moving / still - 1) * 100))?.apply()
    }
    fun core(): String? = file?.getString("CORE", null)

    fun report(): List<String> = Kind.entries.map { kind ->
        val all = times(kind).sorted()
        "${kind.label}: " + if (all.isEmpty()) "not measured yet" else "${all[all.size / 2]} ms (middle of ${all.size}, ${all.first()} to ${all.last()})"
    } + "Whole phone's battery with the wake word on, not charging: ${file?.getString("BATTERY", null) ?: "not measured yet"}" + "Moving core, use of the whole phone against a still one: ${core() ?: "not measured yet"}"
}
