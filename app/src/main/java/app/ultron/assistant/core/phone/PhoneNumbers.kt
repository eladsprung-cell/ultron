package app.ultron.assistant.core.phone

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import app.ultron.assistant.core.control.AndroidScreen
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/** Phone numbers on the screen, and whose they are in the user's own contacts. A number is only offered: a call always asks first. */
class PhoneNumbers @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl, private val screen: Screen, private val pictures: PictureReader, private val contacts: Contacts, private val settings: SettingsStore) {
    /** Null when Ultron may not look here, or cannot. */
    suspend fun onScreen(): List<String>? {
        val view = AndroidScreen(context, control).whole() ?: return null
        if (OfferRules.isPrivate(view, context.packageName, settings.current().helperSkipped)) return null
        val written = view.items.filter { !it.field }.flatMap { found(it.label, country()) }
        // Digits in a picture are read on the phone.
        return (written.ifEmpty { screen.picture()?.let { found(pictures.text(it), country()) }.orEmpty() }).distinctBy(::digits).take(6)
    }

    private fun country(): String {
        val phone = context.getSystemService(TelephonyManager::class.java)
        return listOf(phone.networkCountryIso, phone.simCountryIso, Locale.getDefault().country, "IL").first { !it.isNullOrBlank() }.uppercase(Locale.ROOT)
    }

    /** The name in the contacts, or null. */
    suspend fun name(number: String): String? = contacts.all().firstOrNull { same(it.number, number) }?.name

    companion object {
        private val NUMBER = Regex("""(?<![\w.,/:-])(?:\+?\(?\d[\d \-()\u2010-\u2015]{6,17}\d|\*\d{3,5})(?![\w/:]|[.,]\d)""")
        fun digits(number: String) = number.filter { it.isDigit() || it == '*' }

        internal fun shapes(text: String): List<String> = NUMBER.findAll(text).map { it.value.trim() }.filter { one -> one.startsWith("*") || digits(one).length in 8..15 }.toList()
        /** Only what is a real number in this country, so prices, dates and order numbers mostly stay out. */
        fun found(text: String, country: String): List<String> = shapes(text).filter { it.startsWith("*") || PhoneNumberUtils.formatNumberToE164(it, country) != null }

        /** 052-1234567 and +972521234567 are one number. */
        fun same(a: String, b: String): Boolean {
            val one = digits(a); val two = digits(b)
            return one.isNotEmpty() && (one == two || one.length >= 9 && two.length >= 9 && one.takeLast(9) == two.takeLast(9))
        }
    }
}
