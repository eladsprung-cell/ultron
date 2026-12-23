package app.ultron.assistant.ui.theme

import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.looks.Festive
import app.ultron.assistant.core.looks.Readable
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

/** A designed look. Its colors are made readable here, so no file can break the screens. */
fun paletteOf(color: Int) = Palette(rgb(Readable.bright(color)), rgb(Readable.deep(color)), rgb(Readable.soft(color)), rgb(Readable.deep(color)))
fun rgb(color: Int) = Color(0xFF000000.toInt() or color)

/** What the person who uses the phone chose. */
data class Look(val personality: Personality = Personality.SERIOUS, val living: Boolean = true, /** A look that the user designed or opened. */ val theme: CoreTheme? = null, val festive: Festive? = null, /** The size of the subtitles, or null when they are off. */ val subtitles: Float? = null, /** Playing with the core. */ val play: Boolean = false, /** The core moves with the music. */ val dance: Boolean = false, /** Dim red on black. */ val night: Boolean = false, /** Sparks on a holiday, from a level. */ val sparks: Int = 0, /** Light along the edges while listening or speaking. */ val glow: Boolean = false, /** The core leans with the phone. */ val tilt: Boolean = false, /** Animated moves between screens. */ val cinema: Boolean = false, /** The core shows feelings. */ val feelings: Boolean = false, /** Titles in the futuristic font. */ val sciFont: Boolean = false, /** Sparks under the finger. */ val touch: Boolean = false, /** Bigger letters, fewer things and stronger contrast. */ val big: Boolean = false)
val LocalLook = staticCompositionLocalOf { Look() }

/** The windows above other apps have no Hilt of their own. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LookParts {
    fun settings(): SettingsStore
    fun players(): Players
    fun gate(): Gate
    fun driving(): app.ultron.assistant.core.drive.DrivingState
    fun play(): app.ultron.assistant.ui.core.CorePlay
}
/** Null in a preview or a test without the real application. */
fun Context.lookParts(): LookParts? = runCatching { EntryPointAccessors.fromApplication(applicationContext, LookParts::class.java) }.getOrNull()

/** The holiday wins for its day, then the user's own look, then the personality. */
val Look.dressed: CoreTheme? get() = festive?.holiday?.theme ?: theme
val Look.palette: Palette get() = dressed?.let { paletteOf(it.color) } ?: personality.palette
