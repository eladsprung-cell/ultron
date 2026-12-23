package app.ultron.assistant.core.calls

import android.content.Context
import android.provider.CallLog.Calls
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class CallKind { IN, OUT, MISSED }
data class PastCall(val name: String?, val number: String, val kind: CallKind, val at: Long, val seconds: Long)

/** The phone's own list of calls. Only read, never kept and never sent. The caller checks the permission. */
interface CallHistory { suspend fun since(millis: Long): List<PastCall> }

class AndroidCallHistory @Inject constructor(@param:ApplicationContext private val context: Context) : CallHistory {
    override suspend fun since(millis: Long): List<PastCall> = withContext(Dispatchers.IO) {
        val columns = arrayOf(Calls.CACHED_NAME, Calls.NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION)
        try {
            context.contentResolver.query(Calls.CONTENT_URI, columns, "${Calls.DATE} >= ?", arrayOf(millis.toString()), "${Calls.DATE} DESC")?.use { row ->
                buildList {
                    while (row.moveToNext()) {
                        val kind = when (row.getInt(2)) { Calls.OUTGOING_TYPE -> CallKind.OUT; Calls.INCOMING_TYPE, Calls.ANSWERED_EXTERNALLY_TYPE -> CallKind.IN; Calls.MISSED_TYPE, Calls.REJECTED_TYPE, Calls.BLOCKED_TYPE -> CallKind.MISSED; else -> continue }
                        add(PastCall(row.getString(0)?.takeIf(String::isNotBlank), row.getString(1).orEmpty(), kind, row.getLong(3), row.getLong(4)))
                    }
                }
            }.orEmpty()
        } catch (_: SecurityException) { emptyList() }
    }
}
