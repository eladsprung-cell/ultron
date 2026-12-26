package app.ultron.watch

import app.ultron.watchlink.FromWatch
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch
import app.ultron.watchlink.WatchLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The way to Ultron on the phone. */
interface PhoneLine {
    /** What the phone answers. Null when there is no phone with Ultron near, or it did not answer. */
    suspend fun ask(path: String, words: FromWatch): ToWatch?
    /** What the phone tells while it works. */
    val news: Flow<ToWatch>
}

/** Whether it is certain that the user holds the watch: a screen lock, unlocked, and on the wrist. */
fun interface Proof { suspend fun sure(): Boolean }

sealed interface Screen {
    data object Idle : Screen
    data object Finding : Screen
    data object NoPhone : Screen
    data object TooLate : Screen
    data object NoSpeech : Screen
    data class From(val phone: ToWatch) : Screen
}

/** One talk. Everything is only in memory, and [forget] empties it. */
class Session(private val line: PhoneLine, private val proof: Proof, private val scope: CoroutineScope, private val newId: () -> Long = System::nanoTime) {
    private val mutable = MutableStateFlow<Screen>(Screen.Idle)
    val screen: StateFlow<Screen> = mutable
    private var id = 0L
    private var job: Job? = null

    init {
        scope.launch {
            line.news.collect { news ->
                // Late words about something older are dropped.
                if (news.id == id && id != 0L) mutable.value = if (news.phase == Phase.READY) Screen.Idle else Screen.From(news)
            }
        }
    }

    /** Asks the phone whether the watch is on there. Returns its answer, which also tells its language. */
    suspend fun hello(): ToWatch? {
        val answer = line.ask(WatchLine.HELLO, FromWatch(0))
        if (mutable.value == Screen.Idle && answer != null && answer.phase != Phase.READY) mutable.value = Screen.From(answer)
        return answer
    }

    fun say(text: String) {
        if (text.isBlank()) return
        id = newId()
        val mine = id
        mutable.value = Screen.Finding
        job?.cancel()
        job = scope.launch {
            val answer = line.ask(WatchLine.SAY, FromWatch(mine, text.trim(), proof.sure()))
            settle(mine, answer)
        }
    }

    /** What the phone answers at the end is only a sign that it got the words. The news tell the rest. */
    private fun settle(mine: Long, answer: ToWatch?) {
        if (mine != id) return
        val now = mutable.value
        when {
            answer != null && (answer.phase == Phase.OFF || answer.phase == Phase.KIDS) -> mutable.value = Screen.From(answer)
            answer == null && now == Screen.Finding -> mutable.value = Screen.NoPhone
            answer == null && now is Screen.From && now.phone.phase == Phase.THINKING -> mutable.value = Screen.TooLate
        }
    }

    /** [option] is null for no, 0 for yes, or the number of the option. */
    fun answer(option: Int?) {
        val asked = (mutable.value as? Screen.From)?.phone?.takeIf { it.phase == Phase.ASKING && !it.hidden } ?: return
        val mine = id
        scope.launch {
            // Looked at now, and not when the question came: the watch may have been taken off meanwhile.
            val sure = proof.sure()
            if (option != null && !sure) { if (mine == id) mutable.value = Screen.From(asked.copy(hidden = true, text = "", options = emptyList())); return@launch }
            mutable.value = Screen.From(asked.copy(phase = Phase.THINKING, text = ""))
            settle(mine, line.ask(WatchLine.ANSWER, FromWatch(mine, sure = sure, question = asked.question, option = option ?: FromWatch.NO)))
        }
    }

    fun stop() {
        val mine = id
        forget()
        if (mine != 0L) scope.launch { line.ask(WatchLine.STOP, FromWatch(mine)) }
    }

    /** The user looks away. An open question is closed, because nobody is there to answer it. */
    fun leave() {
        val asking = (mutable.value as? Screen.From)?.phone?.phase == Phase.ASKING
        val hidden = (mutable.value as? Screen.From)?.phone?.hidden == true
        if (asking && !hidden) stop() else forget()
    }

    fun forget() {
        id = 0
        job?.cancel()
        mutable.value = Screen.Idle
    }

    fun noSpeech() { mutable.value = Screen.NoSpeech }
}
