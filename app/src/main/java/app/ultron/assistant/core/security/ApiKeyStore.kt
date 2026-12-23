package app.ultron.assistant.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Encrypts small secrets. Separate from storage so that tests do not need Android Keystore. */
interface SecretBox {
    fun seal(plain: String): String
    /** Null when the text cannot be opened, for example after the phone's keys were reset. */
    fun open(sealed: String): String?
}

/** The encryption key lives in Android Keystore and cannot be read out of it, not even by Ultron. */
class KeystoreSecretBox @Inject constructor() : SecretBox {
    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return encode(cipher.iv) + ":" + encode(cipher.doFinal(plain.toByteArray()))
    }

    override fun open(sealed: String): String? = try {
        val (iv, data) = sealed.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: RuntimeException) {
        // A damaged value (no ":" or bad Base64) or a Keystore glitch means "no key", as the doc promises.
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "ultron_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

@Singleton
class ApiKeyStore @Inject constructor(
    @ApplicationContext context: Context,
    private val box: SecretBox,
) {
    private val file = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val mutableHasKey = MutableStateFlow(file.contains(GEMINI))
    val hasKey: StateFlow<Boolean> = mutableHasKey

    suspend fun read(): String? = withContext(Dispatchers.IO) { file.getString(GEMINI, null)?.let(box::open) }

    suspend fun save(key: String) = withContext(Dispatchers.IO) {
        file.edit(commit = true) { putString(GEMINI, box.seal(key)) }
        mutableHasKey.value = true
    }

    suspend fun delete() = withContext(Dispatchers.IO) {
        file.edit(commit = true) { remove(GEMINI) }
        mutableHasKey.value = false
    }

    private companion object {
        const val GEMINI = "gemini"
    }
}
