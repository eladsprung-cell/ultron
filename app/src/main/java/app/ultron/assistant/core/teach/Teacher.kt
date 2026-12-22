package app.ultron.assistant.core.teach

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What Android reported about the user's finger. */
sealed interface Seen {
    val app: String
    data class Tapped(override val app: String, val label: String, val id: String, val left: Int, val top: Int, val secret: Boolean = false) : Seen
    data class Wrote(override val app: String, val label: String, val id: String, val text: String, val secret: Boolean = false) : Seen
    data class Scrolled(override val app: String, val down: Boolean) : Seen
    data class Moved(override val app: String) : Seen
}

data class TeachState(val recording: Boolean = false, val steps: List<TaughtStep> = emptyList(), val stopped: LocalizedText? = null, val finished: Boolean = false, val repairing: Pair<Long, Int>? = null)

/**
 * Watches while the user does something once, and writes it down by meaning.
 * It never writes down passwords, and stops on login, banking and payment screens.
 */
@Singleton
class Teacher @Inject constructor(private val screen: Screen, private val dao: TaughtDao, @param:MainScope private val scope: CoroutineScope) {
    val state = MutableStateFlow(TeachState())
    private var view: ScreenView? = null
    private var app = ""

    fun start() { view = null; app = ""; state.value = TeachState(recording = true) }
    /** The next thing the user taps takes the place of one step. */
    fun repair(task: Long, index: Int) { view = null; app = ""; state.value = TeachState(recording = true, repairing = task to index) }
    fun cancel() { state.value = TeachState() }
    fun finish() { if (state.value.recording) state.value = if (state.value.repairing != null) TeachState() else state.value.copy(recording = false, finished = true) }

    private fun stop(block: Block) {
        // What was done before this screen is kept, and the user decides about it.
        val why = when (block) {
            Block.MONEY -> LocalizedText("הפסקתי להקליט: זה מסך של בנק או תשלום, ואותם אני לא לומד.", "I stopped recording: this is a banking or payment screen, and I do not learn those.")
            else -> LocalizedText("הפסקתי להקליט. ${block.hebrew}", "I stopped recording. ${block.english}")
        }
        state.value = if (state.value.repairing != null) TeachState() else state.value.copy(recording = false, finished = true, stopped = why)
    }

    @Synchronized fun see(seen: Seen, own: String, homes: Set<String>) {
        if (!state.value.recording || seen.app.isEmpty() || seen.app == own || seen.app in IGNORED) return
        if (seen is Seen.Tapped && seen.secret || seen is Seen.Wrote && seen.secret) return stop(Block.SECRET)
        val now = screen.glance()
        if (now != null && now.app == seen.app) Safety.screen(now, own)?.let { return stop(it) }
        if (seen.app in homes) { app = ""; view = now; return }
        if (seen.app != app) {
            app = seen.app
            // A window that the app before opened is not a new start, but the way back to it is the same: open the app.
            if (state.value.steps.none { it.app == seen.app }) add(TaughtStep(StepKind.OPEN, app = seen.app, then = seen.app))
        }
        when (seen) {
            is Seen.Tapped -> if (seen.label.isNotBlank() || seen.id.isNotBlank()) add(TaughtStep(StepKind.TAP, seen.app, seen.label, seen.id, place(view?.takeIf { it.app == seen.app } ?: now, seen)))
            is Seen.Wrote -> {
                val last = state.value.steps.lastOrNull()
                val step = TaughtStep(StepKind.TYPE, seen.app, seen.label, seen.id, text = seen.text)
                // Every letter is reported by itself. Only the whole text counts.
                if (last?.kind == StepKind.TYPE && last.app == seen.app && last.id == seen.id) replaceLast(step) else if (seen.text.isNotBlank()) add(step)
            }
            is Seen.Scrolled -> state.value.steps.lastOrNull().let { last -> if (last?.kind != StepKind.SCROLL || last.down != seen.down) add(TaughtStep(StepKind.SCROLL, seen.app, down = seen.down)) }
            is Seen.Moved -> state.value.steps.lastOrNull()?.takeIf { it.then != seen.app }?.let { replaceLast(it.copy(then = seen.app)) }
        }
        view = now
        if (state.value.steps.size >= Taught.MOST_STEPS) finish()
    }

    private fun place(view: ScreenView?, tap: Seen.Tapped): Int {
        val same: List<ScreenItem> = view?.items?.filter { it.clickable && it.label.equals(tap.label, true) && (tap.label.isNotBlank() || it.id == tap.id) }.orEmpty()
        return same.indexOfFirst { it.left == tap.left && it.top == tap.top }.coerceAtLeast(0)
    }
    private fun add(step: TaughtStep) {
        val repairing = state.value.repairing ?: return keep(step)
        if (step.kind != StepKind.TAP) return
        state.value = TeachState()
        scope.launch {
            val task = dao.find(repairing.first) ?: return@launch
            dao.update(task.copy(steps = Taught.write(task.list.mapIndexed { i, old -> if (i == repairing.second) step.copy(part = old.part) else old })))
        }
    }
    private fun keep(step: TaughtStep) { state.value = state.value.copy(steps = state.value.steps + step) }
    private fun replaceLast(step: TaughtStep) { state.value = state.value.copy(steps = state.value.steps.dropLast(1) + step) }

    private companion object { val IGNORED = setOf("com.android.systemui", "com.samsung.android.honeyboard", "com.google.android.inputmethod.latin", "com.touchtype.swiftkey") }
}
