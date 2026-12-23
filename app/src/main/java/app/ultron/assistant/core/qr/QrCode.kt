package app.ultron.assistant.core.qr

import android.content.Context
import android.graphics.BitmapFactory
import app.ultron.assistant.core.action.LocalizedText
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.IDN
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What is written in a QR code. It is data: nothing here is ever run or treated as a command. */
sealed interface QrCode {
    data class Web(val address: String) : QrCode
    /** The password is never kept, shown or typed: only whether there is one. */
    data class Wifi(val name: String, val locked: Boolean) : QrCode
    data class Person(val name: String, val number: String?, val email: String?) : QrCode
    data class Event(val title: String, /** As 2026-12-31T20:00. */ val start: String?, val place: String?) : QrCode
    /** Everything else is only shown: also a phone number, a message or a payment. */
    data class Words(val text: String) : QrCode
}

interface QrReader { /** All the codes in a JPEG. */ suspend fun read(picture: ByteArray): List<QrCode> }

/** ML Kit, with its model inside the app: free and without internet. */
@Singleton
class PhoneQrReader @Inject constructor(@param:ApplicationContext private val context: Context) : QrReader {
    private val engine by lazy { BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()) }
    override suspend fun read(picture: ByteArray): List<QrCode> = withContext(Dispatchers.Default) {
        val bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.size) ?: return@withContext emptyList()
        suspendCancellableCoroutine<List<Barcode>> { waiting ->
            engine.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { if (waiting.isActive) waiting.resume(if (it.isSuccessful) it.result.orEmpty() else emptyList()) }
        }.mapNotNull(::understand).distinct()
    }

    private fun understand(code: Barcode): QrCode? {
        val raw = code.rawValue?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return when (code.valueType) {
            Barcode.TYPE_URL -> (code.url?.url ?: raw).let { if (QrSafety.isWeb(it)) QrCode.Web(it) else QrCode.Words(raw) }
            Barcode.TYPE_WIFI -> code.wifi?.let { QrCode.Wifi(it.ssid.orEmpty(), it.encryptionType != Barcode.WiFi.TYPE_OPEN) }
            Barcode.TYPE_CONTACT_INFO -> code.contactInfo?.let { QrCode.Person(it.name?.formattedName.orEmpty(), it.phones.firstOrNull()?.number, it.emails.firstOrNull()?.address) }
            Barcode.TYPE_CALENDAR_EVENT -> code.calendarEvent?.let { event ->
                QrCode.Event(event.summary.orEmpty(), event.start?.let { "%04d-%02d-%02dT%02d:%02d".format(java.util.Locale.ROOT, it.year, it.month, it.day, it.hours.coerceAtLeast(0), it.minutes.coerceAtLeast(0)) }, event.location?.takeIf(String::isNotBlank))
            }
            else -> if (QrSafety.isWeb(raw)) QrCode.Web(raw) else QrCode.Words(raw)
        }
    }
}

/** Reasons to be careful with an address. It can only warn: an address without a warning may still be bad. */
object QrSafety {
    private val SHORT = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "ow.ly", "cutt.ly", "rebrand.ly", "buff.ly", "rb.gy", "shorturl.at", "t.ly", "tiny.cc", "did.li", "qrco.de", "s.id", "v.gd")
    /** Known names, and the addresses that really belong to them. */
    private val KNOWN = mapOf(
        "google" to listOf("google.com", "google.co.il", "goo.gl", "googleapis.com", "withgoogle.com"), "paypal" to listOf("paypal.com", "paypal.me"), "apple" to listOf("apple.com", "icloud.com"), "microsoft" to listOf("microsoft.com", "live.com", "office.com"),
        "amazon" to listOf("amazon.com", "amazon.co.uk", "amazon.de", "amazonaws.com"), "facebook" to listOf("facebook.com", "fb.com"), "instagram" to listOf("instagram.com"), "whatsapp" to listOf("whatsapp.com", "wa.me"), "netflix" to listOf("netflix.com"),
        "leumi" to listOf("leumi.co.il", "bankleumi.co.il"), "hapoalim" to listOf("bankhapoalim.co.il", "bankhapoalim.com"), "discount" to listOf("discountbank.co.il"), "mizrahi" to listOf("mizrahi-tefahot.co.il"), "isracard" to listOf("isracard.co.il"),
        "israelpost" to listOf("israelpost.co.il", "israelpost.com"), "paybox" to listOf("payboxapp.com"), "samsung" to listOf("samsung.com"),
    )
    private val ALIKE = mapOf('0' to 'o', '1' to 'l', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')

    fun isWeb(text: String) = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).matches(text)
    fun host(address: String): String? = runCatching { URI(address).host }.getOrNull()?.lowercase()?.removeSuffix(".")

    fun warnings(address: String): List<LocalizedText> = buildList {
        if (address.startsWith("http://", true)) add(LocalizedText("הכתובת לא מוצפנת (http ולא https).", "The address is not encrypted (http, not https)."))
        val rest = address.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in rest) add(LocalizedText("יש בכתובת סימן @, שיכול להסתיר לאן היא מובילה באמת.", "The address has an @ sign, which can hide where it really leads."))
        val host = host(address) ?: return@buildList add(LocalizedText("לא הצלחתי לקרוא את שם האתר.", "I could not read the name of the site.")).let { }
        fun belongs(to: String) = host == to || host.endsWith(".$to")
        if (SHORT.any(::belongs)) add(LocalizedText("זו כתובת מקוצרת. היא מסתירה לאן מגיעים.", "This is a shortened address. It hides where it leads."))
        if (Regex("""[\d.]+|\[.*""").matches(host)) add(LocalizedText("במקום שם של אתר יש רק מספרים.", "Instead of a name, the site is only numbers."))
        if (host.any { it.code > 127 } || "xn--" in host) add(LocalizedText("יש בשם האתר אותיות משפה אחרת, שיכולות להתחזות לאתר מוכר: ${runCatching { IDN.toASCII(host) }.getOrDefault(host)}", "The name has letters of another alphabet, which can imitate a known site: ${runCatching { IDN.toASCII(host) }.getOrDefault(host)}"))
        val plain = host.map { ALIKE[it] ?: it }.joinToString("").replace("rn", "m").replace("vv", "w")
        val parts = plain.split('.', '-')
        KNOWN.entries.find { (name, own) -> own.none(::belongs) && (name in plain || parts.any { near(it, name) }) }
            ?.let { (name, _) -> add(LocalizedText("זה נראה כמו $name, אבל זו לא הכתובת שלהם.", "This looks like $name, but it is not their address.")) }
    }

    /** One letter is different, missing or too many. Only for names that are long enough. */
    private fun near(a: String, b: String): Boolean {
        if (b.length < 5 || kotlin.math.abs(a.length - b.length) > 1 || a == b) return false
        val start = a.commonPrefixWith(b).length; val end = a.drop(start).commonSuffixWith(b.drop(start)).length
        return maxOf(a.length, b.length) - start - end <= 1
    }

    fun describe(code: QrCode): LocalizedText = when (code) {
        is QrCode.Web -> LocalizedText("הקוד מוביל לכתובת:\n${code.address}", "The code leads to:\n${code.address}")
        is QrCode.Wifi -> if (code.locked) LocalizedText("רשת Wi-Fi בשם \"${code.name}\", עם סיסמה. את הסיסמה אני לא קורא ולא מקליד.", "A Wi-Fi network named \"${code.name}\", with a password. I do not read or type the password.") else LocalizedText("רשת Wi-Fi פתוחה בשם \"${code.name}\". אין בה סיסמה, אז אחרים יכולים לראות מה עובר בה.", "An open Wi-Fi network named \"${code.name}\". It has no password, so others may see what passes there.")
        is QrCode.Person -> listOfNotNull(code.name, code.number, code.email).filter(String::isNotBlank).joinToString(", ").let { LocalizedText("איש קשר: $it", "A contact: $it") }
        is QrCode.Event -> listOfNotNull(code.title, code.start?.replace('T', ' '), code.place).filter(String::isNotBlank).joinToString(", ").let { LocalizedText("אירוע: $it", "An event: $it") }
        is QrCode.Words -> LocalizedText("כתוב בקוד:\n${code.text.take(500)}", "The code says:\n${code.text.take(500)}")
    }
    fun full(code: QrCode): LocalizedText {
        val warned = if (code is QrCode.Web) warnings(code.address) else emptyList()
        return describe(code).let { said -> if (warned.isEmpty()) said else LocalizedText("${said.hebrew}\nזהירות: ${warned.joinToString(" ") { it.hebrew }}", "${said.english}\nCareful: ${warned.joinToString(" ") { it.english }}") }
    }
}
