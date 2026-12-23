package app.ultron.assistant.ui.theme

import app.ultron.assistant.core.persona.OwnPersona
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.looks.Festivals
import java.time.LocalDate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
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

/** Ultron is always dark: near-black, dark red and silver. A personality changes only the accents. */
@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = remember { context.lookParts()?.settings()?.settings ?: emptyFlow() }
    val look by remember { settings.map { val kids = context.lookParts()?.gate()?.kids == true; Look(it.personality, it.livingCore, if (kids) null else CoreTheme.read(it.coreLook).let { look -> OwnPersona.all(it.ownPersonas).find { one -> one.name == it.ownPersona }?.color?.let { color -> (look ?: CoreTheme()).copy(color = color) } ?: look }, if (kids) null else Festivals.today(it, LocalDate.now()), it.subtitleSize.takeIf { _ -> it.subtitles }, it.corePlay && !kids, it.coreDance && !kids) } }.collectAsState(Look())
    UltronTheme(look, content)
}

@Composable
fun UltronTheme(look: Look, content: @Composable () -> Unit) {
    val scheme = remember(look) {
        look.palette.let { val plain = Scheme.copy(primary = it.soft, primaryContainer = it.container, secondaryContainer = it.container); if (look.dressed == null) plain else plain.copy(onPrimary = UltronColors.NearBlack) }
    }
    CompositionLocalProvider(LocalLook provides look) { MaterialTheme(colorScheme = scheme, content = content) }
}
