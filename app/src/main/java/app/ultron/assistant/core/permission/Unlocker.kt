package app.ultron.assistant.core.permission

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.ultron.assistant.R
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Asks Android to unlock the phone. Android shows its own PIN, fingerprint or face screen, and tells only yes or no. */
@Singleton
class Unlocker @Inject constructor(@param:ApplicationContext private val context: Context) {
    private var waiting: CompletableDeferred<Boolean>? = null
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    suspend fun unlock(): Boolean {
        waiting?.complete(false)
        val answer = CompletableDeferred<Boolean>().also { waiting = it }
        if (runCatching { context.startActivity(Intent(context, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) return false
        val opened = withTimeoutOrNull(WAIT_MILLIS) { answer.await() } == true
        // The answer alone is not enough. The phone itself has to be unlocked.
        return opened && !keyguard.isDeviceLocked
    }

    fun finished(unlocked: Boolean) { waiting?.complete(unlocked) }

    private companion object { const val WAIT_MILLIS = 60_000L }
}

@AndroidEntryPoint
class UnlockActivity : AppCompatActivity() {
    @Inject lateinit var unlocker: Unlocker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { UltronTheme { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.unlock_title), color = Color.White, style = MaterialTheme.typography.titleLarge) } } }
        fun end(unlocked: Boolean) { unlocker.finished(unlocked); finish() }
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = end(true)
            override fun onDismissCancelled() = end(false)
            override fun onDismissError() = end(!getSystemService(KeyguardManager::class.java).isDeviceLocked)
        })
    }

    override fun onDestroy() {
        if (isFinishing) unlocker.finished(false) // Has no effect after a real answer.
        super.onDestroy()
    }
}
