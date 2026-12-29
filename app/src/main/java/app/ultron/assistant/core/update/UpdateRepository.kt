package app.ultron.assistant.core.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.ultron.assistant.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex

sealed interface UpdateState {
    data object NotChecked : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: Release, val apk: File) : UpdateState
    data class Failed(val error: UpdateError) : UpdateState
}

@Singleton
class UpdateRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val source: ReleaseSource,
) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.NotChecked)
    val state: StateFlow<UpdateState> = mutableState
    private val busy = Mutex()

    suspend fun check() = exclusively {
        mutableState.value = UpdateState.Checking
        val release = source.latest()
        val installed = requireNotNull(AppVersion.parse(BuildConfig.VERSION_NAME))
        mutableState.value =
            if (release.version > installed) UpdateState.Available(release) else UpdateState.UpToDate
    }

    /** Found by [UpdateNews], so that the page already offers it. Never in the way of a download. */
    fun found(release: Release) {
        val now = mutableState.value
        if (now is UpdateState.NotChecked || now is UpdateState.UpToDate || now is UpdateState.Failed) mutableState.compareAndSet(now, UpdateState.Available(release))
    }

    suspend fun download(release: Release) = exclusively {
        mutableState.value = UpdateState.Downloading(release, 0f)
        val folder = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val apk = File(folder, "ultron-${release.version}.apk")
        source.download(release, apk) { mutableState.value = UpdateState.Downloading(release, it) }
        mutableState.value = UpdateState.ReadyToInstall(release, apk)
    }

    /** Opens Android's own installer, which also checks that the signing key is the same. */
    fun installIntent(apk: File): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(
            FileProvider.getUriForFile(context, "${context.packageName}.files", apk),
            "application/vnd.android.package-archive",
        )
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private suspend fun exclusively(block: suspend () -> Unit) {
        if (!busy.tryLock()) return
        val before = mutableState.value
        try {
            block()
        } catch (e: CancellationException) {
            mutableState.value = before
            throw e
        } catch (e: UpdateException) {
            mutableState.value = UpdateState.Failed(e.error)
        } finally {
            busy.unlock()
        }
    }
}
