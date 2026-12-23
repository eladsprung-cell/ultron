package app.ultron.assistant.core.language

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

enum class AppLanguage(private val tag: String) {
    SYSTEM(""), HEBREW("he"), ENGLISH("en");

    /** Applies at once and is remembered by Android (or by AppCompat on Android 12). */
    fun apply() = AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))

    companion object {
        fun current(): AppLanguage = when (AppCompatDelegate.getApplicationLocales()[0]?.language) {
            // Older Android versions still use the previous code for Hebrew.
            "he", "iw" -> HEBREW
            "en" -> ENGLISH
            else -> SYSTEM
        }

        /** Whether the screens are in Hebrew: the app's own choice, or else the phone's language when it is left on "System". */
        fun isHebrew(): Boolean = when (current()) {
            HEBREW -> true
            ENGLISH -> false
            SYSTEM -> java.util.Locale.getDefault().language.let { it == "he" || it == "iw" }
        }
    }
}
