package app.ultron.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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

/** Ultron is always dark: near-black, dark red and silver. */
@Composable
fun UltronTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Scheme, content = content)
