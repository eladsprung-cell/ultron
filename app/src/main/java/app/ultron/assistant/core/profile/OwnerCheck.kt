package app.ultron.assistant.core.profile

import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import androidx.appcompat.app.AppCompatActivity
import app.ultron.assistant.R
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Android's own fingerprint or PIN window. Ultron hears only yes or no. */
interface OwnerCheck {
    /** False when the phone has no screen lock, so nothing could keep a child inside Kids Mode. */
    val possible: Boolean
    suspend fun ask(): Boolean
}

@Singleton
class AndroidOwnerCheck @Inject constructor(@param:ApplicationContext private val context: Context) : OwnerCheck {
    private var waiting: CompletableDeferred<Boolean>? = null
    override val possible get() = context.getSystemService(BiometricManager::class.java).canAuthenticate(KINDS) == BiometricManager.BIOMETRIC_SUCCESS

    override suspend fun ask(): Boolean {
        waiting?.complete(false)
        val answer = CompletableDeferred<Boolean>().also { waiting = it }
        if (runCatching { context.startActivity(Intent(context, OwnerCheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) return false
        return withTimeoutOrNull(120_000) { answer.await() } == true
    }

    fun finished(yes: Boolean) { waiting?.complete(yes) }

    companion object { const val KINDS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL }
}

@AndroidEntryPoint
class OwnerCheckActivity : AppCompatActivity() {
    @Inject lateinit var check: AndroidOwnerCheck
    private val stop = CancellationSignal()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fun end(yes: Boolean) { check.finished(yes); finish() }
        BiometricPrompt.Builder(this).setTitle(getString(R.string.kids_leave)).setDescription(getString(R.string.kids_leave_note))
            .setAllowedAuthenticators(AndroidOwnerCheck.KINDS).build()
            .authenticate(stop, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = end(true)
                override fun onAuthenticationError(code: Int, message: CharSequence) = end(false)
            })
    }

    override fun onDestroy() {
        stop.cancel()
        if (isFinishing) check.finished(false) // Has no effect after a real answer.
        super.onDestroy()
    }
}
