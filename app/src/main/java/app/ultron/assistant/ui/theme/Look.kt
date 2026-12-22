package app.ultron.assistant.ui.theme

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** The colours of a personality. All of them stay dark, with silver and a warm red family. */
data class Palette(val bright: Color, val deep: Color, val soft: Color, val container: Color)

val Personality.palette get() = when (this) {
    Personality.SERIOUS -> Palette(UltronColors.Red, UltronColors.DeepRed, UltronColors.Ember, UltronColors.DeepRed)
    Personality.SARCASTIC -> Palette(Color(0xFFFF6A3D), Color(0xFF7A2B12), Color(0xFFFFC2A3), Color(0xFF6B2A14))
    Personality.VILLAIN -> Palette(Color(0xFFD0104C), Color(0xFF3E0A3A), Color(0xFFFFA9C6), Color(0xFF5A0F3C))
}

/** What the person who uses the phone chose. */
data class Look(val personality: Personality = Personality.SERIOUS, val living: Boolean = true)
val LocalLook = staticCompositionLocalOf { Look() }

/** The windows above other apps have no Hilt of their own. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LookParts {
    fun settings(): SettingsStore
    fun players(): Players
}
/** Null in a preview or a test without the real application. */
fun Context.lookParts(): LookParts? = runCatching { EntryPointAccessors.fromApplication(applicationContext, LookParts::class.java) }.getOrNull()
