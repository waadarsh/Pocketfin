package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Taken from the app icon: purple #AA5CC3 to blue #00A4DC on navy #101526
private val DarkColors = darkColorScheme(
    primary = Color(0xFFE5B4F6),
    onPrimary = Color(0xFF45105A),
    primaryContainer = Color(0xFF5E2C73),
    onPrimaryContainer = Color(0xFFF8D8FF),
    secondary = Color(0xFF7FD0FF),
    onSecondary = Color(0xFF00344A),
    secondaryContainer = Color(0xFF004C6A),
    onSecondaryContainer = Color(0xFFC5E7FF),
    tertiary = Color(0xFF7DDBA8),
    onTertiary = Color(0xFF003921),
    tertiaryContainer = Color(0xFF005233),
    onTertiaryContainer = Color(0xFF99F7C3),
    background = Color(0xFF101526),
    onBackground = Color(0xFFE2E2EF),
    surface = Color(0xFF101526),
    onSurface = Color(0xFFE2E2EF),
    surfaceVariant = Color(0xFF454859),
    onSurfaceVariant = Color(0xFFC6C5D8),
    surfaceContainerLowest = Color(0xFF0A0F1F),
    surfaceContainerLow = Color(0xFF181D2F),
    surfaceContainer = Color(0xFF1C2134),
    surfaceContainerHigh = Color(0xFF272C3F),
    surfaceContainerHighest = Color(0xFF32374A),
    outline = Color(0xFF8F90A1),
    outlineVariant = Color(0xFF454859),
)

// The same colours on true black. Containers stay a step above it, so that cards can still be seen.
private val OledColors = DarkColors.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF101218),
    surfaceContainer = Color(0xFF15171F),
    surfaceContainerHigh = Color(0xFF1C1F29),
    surfaceContainerHighest = Color(0xFF272B37),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val LightColors = expressiveLightColorScheme().copy(
    primary = Color(0xFF80438F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF8D8FF),
    onPrimaryContainer = Color(0xFF330045),
    secondary = Color(0xFF00658A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC5E7FF),
    onSecondaryContainer = Color(0xFF001E2D),
    tertiary = Color(0xFF006C45),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF99F7C3),
    onTertiaryContainer = Color(0xFF002112),
    background = Color(0xFFFCF8FF),
    onBackground = Color(0xFF191B28),
    surface = Color(0xFFFCF8FF),
    onSurface = Color(0xFF191B28),
    surfaceVariant = Color(0xFFE3E1F4),
    onSurfaceVariant = Color(0xFF454859),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2FC),
    surfaceContainer = Color(0xFFF0ECF8),
    surfaceContainerHigh = Color(0xFFEAE7F3),
    surfaceContainerHighest = Color(0xFFE4E1ED),
    outline = Color(0xFF767688),
    outlineVariant = Color(0xFFC6C5D8),
)

/** Material has no warning role, so the log's warnings get their own amber. */
internal fun warningColor(dark: Boolean) = if (dark) Color(0xFFF5C76E) else Color(0xFF7A5900)

internal fun pocketfinColors(dark: Boolean, oled: Boolean) = when {
    !dark -> LightColors
    oled -> OledColors
    else -> DarkColors
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PocketfinTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = pocketfinColors(dark, Oled.wanted(LocalContext.current)),
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
