package app.ultron.assistant.core.info

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.os.CancellationSignal
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Where the phone is, roughly. The caller checks the permission. Nothing is saved. */
fun interface PlaceFinder { suspend fun here(): Place? }

class AndroidPlaceFinder @Inject constructor(@param:ApplicationContext private val context: Context) : PlaceFinder {
    @SuppressLint("MissingPermission")
    override suspend fun here(): Place? {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull { manager.hasProvider(it) && manager.isProviderEnabled(it) } ?: return null
        return runCatching {
            val last = manager.getLastKnownLocation(provider)?.takeIf { System.currentTimeMillis() - it.time < 60 * 60_000 }
            last ?: withTimeoutOrNull(8_000) {
                suspendCancellableCoroutine { waiting ->
                    val stop = CancellationSignal()
                    waiting.invokeOnCancellation { stop.cancel() }
                    manager.getCurrentLocation(provider, stop, context.mainExecutor) { if (waiting.isActive) waiting.resume(it) }
                }
            }
        }.getOrNull()?.let { Place("", it.latitude, it.longitude) }
    }
}
