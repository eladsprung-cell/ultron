package app.ultron.assistant.core.friends

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.signature.PredefinedSignatureParameters
import com.google.crypto.tink.signature.SignatureConfig
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64
import org.json.JSONArray

private val encoder = Base64.getUrlEncoder().withoutPadding()
internal fun ByteArray.text(): String = encoder.encodeToString(this)
internal fun String.bytes(): ByteArray = Base64.getUrlDecoder().decode(this)

/** What a friend may know: the keys that lock a message for this phone, and that check its signature. */
data class PublicKeys(val lock: String, val sign: String) {
    val id: String get() = MessageDigest.getInstance("SHA-256").digest("$lock.$sign".toByteArray()).copyOf(12).text()
}

/**
 * Encryption from phone to phone. Everything is done by Google's Tink library: HPKE (RFC 9180) locks a message for one
 * phone, and Ed25519 signs it. The server in the middle sees only the locked bytes, their size and the time.
 */
class FriendKeys private constructor(private val lock: KeysetHandle, private val sign: KeysetHandle) {
    val public = PublicKeys(TinkProtoKeysetFormat.serializeKeysetWithoutSecret(lock.publicKeysetHandle).text(), TinkProtoKeysetFormat.serializeKeysetWithoutSecret(sign.publicKeysetHandle).text())

    /** Secret. Only for the encrypted storage of this phone. */
    fun secret(): String = JSONArray(listOf(lock, sign).map { TinkProtoKeysetFormat.serializeKeyset(it, InsecureSecretKeyAccess.get()).text() }).toString()

    /** The signature also covers who it is for, so that a friend cannot pass it on as if it was written to someone else. */
    fun seal(text: String, to: PublicKeys): String {
        val body = text.toByteArray()
        val signature = sign.getPrimitive(RegistryConfiguration.get(), PublicKeySign::class.java).sign(context(public.id, to.id) + body)
        val packed = byteArrayOf((signature.size shr 8).toByte(), signature.size.toByte()) + signature + body
        return TinkProtoKeysetFormat.parseKeysetWithoutSecret(to.lock.bytes()).getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java).encrypt(packed, context("", to.id)).text()
    }

    /** The unlocked bytes, before anyone knows who wrote them. Null when they were not locked for this phone. */
    fun open(sealed: String): Opened? = try {
        val packed = lock.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java).decrypt(sealed.bytes(), context("", public.id))
        val size = (packed[0].toInt() and 255 shl 8) or (packed[1].toInt() and 255)
        Opened(packed.copyOfRange(2, 2 + size), packed.copyOfRange(2 + size, packed.size))
    } catch (_: GeneralSecurityException) { null } catch (_: IllegalArgumentException) { null } catch (_: IndexOutOfBoundsException) { null }

    inner class Opened internal constructor(private val signature: ByteArray, private val body: ByteArray) {
        /** Only for finding out who claims to have written it. */
        val claimed get() = String(body)
        fun isFrom(writer: PublicKeys): Boolean = try {
            TinkProtoKeysetFormat.parseKeysetWithoutSecret(writer.sign.bytes()).getPrimitive(RegistryConfiguration.get(), PublicKeyVerify::class.java).verify(signature, context(writer.id, public.id) + body)
            true
        } catch (_: GeneralSecurityException) { false } catch (_: IllegalArgumentException) { false }
    }

    companion object {
        init { HybridConfig.register(); SignatureConfig.register() }
        private fun context(from: String, to: String) = "ultron-friends-1|$from|$to|".toByteArray()

        fun new() = FriendKeys(
            KeysetHandle.generateNew(HpkeParameters.builder().setVariant(HpkeParameters.Variant.NO_PREFIX).setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256).setKdfId(HpkeParameters.KdfId.HKDF_SHA256).setAeadId(HpkeParameters.AeadId.AES_256_GCM).build()),
            KeysetHandle.generateNew(PredefinedSignatureParameters.ED25519WithRawOutput),
        )
        fun read(secret: String): FriendKeys = JSONArray(secret).let { all -> List(2) { TinkProtoKeysetFormat.parseKeyset(all.getString(it).bytes(), InsecureSecretKeyAccess.get()) } }.let { (lock, sign) -> FriendKeys(lock, sign) }

        /** The same 20 digits on both phones. When someone in the middle changed the keys, they differ. */
        fun safetyNumber(a: PublicKeys, b: PublicKeys): String {
            val both = listOf("${a.lock}.${a.sign}", "${b.lock}.${b.sign}").sorted().joinToString("|")
            val hash = MessageDigest.getInstance("SHA-256").digest("ultron-safety-1|$both".toByteArray())
            return (0 until 5).joinToString(" ") { i -> "%04d".format(java.util.Locale.ROOT, ((hash[i * 4].toLong() and 255 shl 24) or (hash[i * 4 + 1].toLong() and 255 shl 16) or (hash[i * 4 + 2].toLong() and 255 shl 8) or (hash[i * 4 + 3].toLong() and 255)) % 10_000) }
        }
    }
}
