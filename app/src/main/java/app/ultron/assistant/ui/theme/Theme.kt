package app.ultron.assistant.ui.theme

import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import app.ultron.assistant.core.handy.Levels
import app.ultron.assistant.core.looks.NightLook
import app.ultron.assistant.core.persona.OwnPersona
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.looks.Festivals
import java.time.LocalDate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import app.ultron.assistant.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import androidx.compose.ui.graphics.Color

object UltronColors {
    val NearBlack = Color(0xFF0B0709)
    val Panel = Color(0xFF181113)
    val PanelRaised = Color(0xFF241A1D)
    val DeepRed = Color(0xFF6E1118)
    val Red = Color(0xFFE5322D)
    val Ember = Color(0xFFFFB4A8)
    val Silver = Color(0xFFC9CDD2)
    val DimSilver = Color(0xFFA3A8AF)
    val White = Color(0xFFF3F1F1)
    val Amber = Color(0xFFFFB74D)
}

private val Scheme = darkColorScheme(
    primary = UltronColors.Ember,
    onPrimary = Color(0xFF4A0508),
    primaryContainer = UltronColors.DeepRed,
    onPrimaryContainer = UltronColors.White,
    secondary = UltronColors.Silver,
    onSecondary = UltronColors.NearBlack,
    secondaryContainer = UltronColors.DeepRed,
    onSecondaryContainer = UltronColors.White,
    background = UltronColors.NearBlack,
    onBackground = UltronColors.White,
    surface = UltronColors.NearBlack,
    onSurface = UltronColors.White,
    onSurfaceVariant = UltronColors.DimSilver,
    surfaceContainer = UltronColors.Panel,
    surfaceContainerHigh = UltronColors.PanelRaised,
    surfaceContainerHighest = UltronColors.PanelRaised,
    outline = Color(0xFF7A7F86),
    outlineVariant = Color(0xFF3A2D30),
    error = UltronColors.Amber,
    onError = UltronColors.NearBlack,
)

/** Handjet, with its own Hebrew letters (docs/FONT.md). It is narrow and low, so it is drawn bigger. Only titles: everything that is read stays in the phone's font. */
private val Sci = FontFamily(Font(R.font.ultron_titles))
private val SciTitles = Typography().run {
    fun TextStyle.sci() = copy(fontFamily = Sci, fontSize = fontSize * 1.22f, lineHeight = lineHeight * 1.12f, fontWeight = FontWeight.Normal, letterSpacing = 0.5.sp)
    copy(displayLarge = displayLarge.sci(), displayMedium = displayMedium.sci(), displaySmall = displaySmall.sci(), headlineLarge = headlineLarge.sci(), headlineMedium = headlineMedium.sci(), headlineSmall = headlineSmall.sci(), titleLarge = titleLarge.sci(), titleMedium = titleMedium.sci(), titleSmall = titleSmall.sci())
}

/** Readable on black, without white light. */
private val NightText = Color(0xFFE09A92)
private val NightDim = Color(0xFFB8776F)

/** Now, and again at every minute, so that the night look comes by itself. */
private fun minutes() = flow { while (true) { val now = LocalDateTime.now(); emit(now); delay(60_000L - now.second * 1_000L) } }

/** Ultron is always dark: near-black, dark red and silver. A personality changes only the accents. */
@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = remember { context.lookParts()?.settings()?.settings ?: emptyFlow() }
    val driving = remember { context.lookParts()?.driving()?.on ?: kotlinx.coroutines.flow.MutableStateFlow(false) }
    val look by remember { combine(settings, minutes(), driving, app.ultron.assistant.core.kids.Stories.telling) { it, time, drives, story -> val kids = context.lookParts()?.gate()?.kids == true; Look(it.personality, it.livingCore, if (kids) null else CoreTheme.read(it.coreLook).let { look -> OwnPersona.all(it.ownPersonas).find { one -> one.name == it.ownPersona }?.color?.let { color -> (look ?: CoreTheme()).copy(color = color) } ?: look }, if (kids) null else Festivals.today(it, LocalDate.now()), it.subtitleSize.takeIf { _ -> it.subtitles }, it.corePlay && !kids, it.coreDance && !kids, glow = it.edgeGlow && !kids, tilt = it.coreTilt && !kids, cinema = it.cinema && !kids, feelings = it.coreFeelings && !kids, sciFont = it.sciFont && !kids, touch = it.touchSparks && !kids, big = it.bigText || it.bigTextDriving && drives, sparks = if (it.levels && Levels.read(it.levelScore).level >= Levels.HOLIDAY) 24 else 0).let { look -> if (story || !kids && NightLook.now(it, time)) look.copy(theme = NightLook.dim(look.theme), festive = null, night = true) else look } }.distinctUntilChanged() }.collectAsState(Look())
    UltronTheme(look, content)
}

@Composable
fun UltronTheme(look: Look, content: @Composable () -> Unit) {
    val scheme = remember(look) {
        if (look.night) look.palette.let {
            Scheme.copy(
                primary = it.soft, onPrimary = Color.Black, primaryContainer = it.container, secondaryContainer = it.container, background = Color.Black, surface = Color.Black, onBackground = NightText, onSurface = NightText, onSurfaceVariant = NightDim,
                onPrimaryContainer = NightText, onSecondaryContainer = NightText, surfaceContainer = Color(0xFF150606), surfaceContainerHigh = Color(0xFF1D0909), surfaceContainerHighest = Color(0xFF1D0909), outline = Color(0xFF7A3F3A), outlineVariant = Color(0xFF3A1816),
            )
        } else look.palette.let { val plain = Scheme.copy(primary = it.soft, primaryContainer = it.container, secondaryContainer = it.container); if (look.dressed == null) plain else plain.copy(onPrimary = UltronColors.NearBlack) }
    }
    val usual = androidx.compose.ui.platform.LocalDensity.current
    // On top of what is chosen in Android, but never so big that a word does not fit in a line.
    val density = if (look.big) androidx.compose.ui.unit.Density(usual.density, (usual.fontScale * 1.3f).coerceIn(usual.fontScale, maxOf(2f, usual.fontScale))) else usual
    val clear = if (look.big && !look.night) scheme.copy(onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = UltronColors.Silver, outline = UltronColors.Silver, background = Color.Black, surface = Color.Black) else scheme
    CompositionLocalProvider(LocalLook provides look, androidx.compose.ui.platform.LocalDensity provides density) { MaterialTheme(colorScheme = clear, typography = if (look.sciFont) SciTitles else Typography(), content = content) }
}
