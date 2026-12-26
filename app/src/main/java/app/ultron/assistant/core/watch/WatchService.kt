package app.ultron.assistant.core.watch

import android.content.Context
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.wake.WakeWindow
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.tasks.asTask
import kotlinx.coroutines.tasks.await

/**
 * Google Play services starts this when the watch app asks something. It only delivers messages from an app with
 * the same name and the same signature, so no other app can speak for the watch.
 */
@AndroidEntryPoint
class WatchService : WearableListenerService() {
    @Inject lateinit var link: Lazy<WatchLink>
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onRequest(node: String, path: String, data: ByteArray): Task<ByteArray>? = scope.async {
        try {
            link.get().receive(node, path, data)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (problem: Exception) {
            ErrorLog.note("watch", problem)
            ByteArray(0)
        }
    }.asTask()
}

class DataLayer @Inject constructor(@param:ApplicationContext private val context: Context) : WatchNet {
    override suspend fun send(node: String, path: String, bytes: ByteArray) {
        try { Wearable.getMessageClient(context).sendMessage(node, path, bytes).await() } catch (_: ApiException) { /* The watch is away. */ }
    }
}

class QuestionOnPhone @Inject constructor(private val window: WakeWindow) : PhoneScreen { override fun show() = window.showNow() }
