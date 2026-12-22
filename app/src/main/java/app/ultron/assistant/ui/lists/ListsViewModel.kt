package app.ultron.assistant.ui.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.lists.UserList
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.Stopwatch
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ListsViewModel @Inject constructor(
    private val scheduler: Scheduler,
    private val lists: Lists,
    private val permissions: PermissionManager,
    val stopwatch: Stopwatch,
) : ViewModel() {
    private fun <T> Flow<List<T>>.state(): StateFlow<List<T>> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scheduled: StateFlow<List<Scheduled>> = scheduler.items.state()
    val userLists: StateFlow<List<UserList>> = lists.userLists.state()
    val items: StateFlow<List<ListItem>> = lists.items.state()

    fun notificationsOff() = !permissions.isGranted(AppPermission.NOTIFICATIONS)

    private fun run(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    fun startTimer(minutes: Double, name: String) = run { scheduler.startTimer((minutes * 60).toLong().coerceAtLeast(1), name.trim()) }
    fun pause(timer: Scheduled) = run { scheduler.pause(timer) }
    fun resume(timer: Scheduled) = run { scheduler.resume(timer) }
    fun addMinute(timer: Scheduled) = run { scheduler.addTime(timer, 60) }
    fun enable(alarm: Scheduled, on: Boolean) = run { scheduler.enable(alarm, on) }
    fun delete(item: Scheduled) = run { scheduler.delete(item.id) }

    fun addAlarm(hour: Int, minute: Int, days: Set<DayOfWeek>, name: String) = run {
        val now = scheduler.localNow()
        val today = now.toLocalDate().atTime(hour, minute)
        scheduler.plan(Kind.ALARM, if (today > now) today else today.plusDays(1), days, name.trim())
    }

    fun addReminder(time: LocalDateTime, text: String, onResult: (Boolean) -> Unit) = run {
        onResult(scheduler.plan(Kind.REMINDER, time, label = text.trim()) != null)
    }

    fun addItem(list: String, text: String) = run { lists.add(list, text) }
    fun setDone(item: ListItem, done: Boolean) = run { lists.setDone(item.id, done) }
    fun delete(item: ListItem) = run { lists.delete(item.id) }
    fun clear(list: String) = run { lists.clear(list) }
    fun create(name: String) = run { lists.create(name) }
    fun deleteList(name: String) = run { lists.deleteList(name) }
}
