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
    }
}
