package cardpotli.app.ui

import android.app.UiModeManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import cardpotli.app.AppTheme
import cardpotli.app.Appearance
import cardpotli.app.Look

/**
 * The colours of one theme, light or dark. Text, [muted] and [accent] reach a contrast of 4.5:1 on
 * every surface they are used on, and [outline] reaches 3:1.
 */
private class Palette(
    val background: Long,
    val surface: Long,
    val raised: Long,
    val highest: Long,
    val text: Long,
    val muted: Long,
    val line: Long,
    val outline: Long,
    val accent: Long,
    val accentSoft: Long,
)

private val light = mapOf(
    AppTheme.MINT to
        Palette(0xF2F8F4, 0xFFFFFF, 0xE8F2EB, 0xDCEBE1, 0x17251D, 0x5F6A62, 0xDFE9E2, 0x748078, 0x027A54, 0xDFF2E8),
    AppTheme.INDIGO to
        Palette(0xF5F5FB, 0xFFFFFF, 0xEDEDF8, 0xE4E4F3, 0x1D1D31, 0x646479, 0xE3E3F0, 0x77778D, 0x5A59D4, 0xE8E8FB),
    AppTheme.CORAL to
        Palette(0xFFF7F2, 0xFFFFFF, 0xFFF0E8, 0xFFE5D8, 0x2C201B, 0x78655C, 0xF0E3DC, 0x8C786F, 0xB84702, 0xFFEADF),
    AppTheme.TEAL to
        Palette(0xF1F8FA, 0xFFFFFF, 0xE5F2F5, 0xD9EDF1, 0x15262B, 0x5A6B72, 0xDEEAED, 0x71838A, 0x03768A, 0xDFF2F6),
)

private val dark = mapOf(
    AppTheme.MINT to
        Palette(0x080E0B, 0x111A15, 0x17231C, 0x203128, 0xF0F6F1, 0x9AA99F, 0x25352B, 0x64746A, 0x55C99A, 0x153A2B),
    AppTheme.INDIGO to
        Palette(0x0B0B15, 0x151525, 0x1D1D33, 0x292943, 0xF2F1FF, 0xA1A0BA, 0x2C2C45, 0x6C6C85, 0x9694FF, 0x28274D),
    AppTheme.CORAL to
        Palette(0x100B09, 0x1B1310, 0x281A15, 0x382319, 0xFFF3ED, 0xB8A197, 0x392720, 0x7C685F, 0xFF9A61, 0x472619),
    AppTheme.TEAL to
        Palette(0x071014, 0x101D22, 0x16272D, 0x1E353D, 0xEEF8FA, 0x9AADB2, 0x294047, 0x62777D, 0x41C2D4, 0x123C45),
)

private val Long.asColour get() = Color(0xFF000000 or this)

/** The theme's main colour, for showing the choice in Settings. */
fun AppTheme.accent(isDark: Boolean) = (if (isDark) dark else light).getValue(this).accent.asColour

private fun colours(theme: AppTheme, isDark: Boolean): ColorScheme = with((if (isDark) dark else light).getValue(theme)) {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val onAccent = if (isDark) background.asColour else Color.White
    base.copy(
        primary = accent.asColour,
        onPrimary = onAccent,
        primaryContainer = accentSoft.asColour,
        onPrimaryContainer = accent.asColour,
        inversePrimary = accentSoft.asColour,
        secondary = accent.asColour,
        onSecondary = onAccent,
        secondaryContainer = accentSoft.asColour,
        onSecondaryContainer = accent.asColour,
        tertiary = accent.asColour,
        onTertiary = onAccent,
        tertiaryContainer = accentSoft.asColour,
        onTertiaryContainer = accent.asColour,
        background = background.asColour,
        onBackground = text.asColour,
        surface = surface.asColour,
        onSurface = text.asColour,
        surfaceVariant = highest.asColour,
        onSurfaceVariant = muted.asColour,
        surfaceTint = Color.Transparent,
        inverseSurface = text.asColour,
        inverseOnSurface = background.asColour,
        surfaceDim = background.asColour,
        surfaceBright = surface.asColour,
        surfaceContainerLowest = surface.asColour,
        surfaceContainerLow = surface.asColour,
        surfaceContainer = surface.asColour,
        surfaceContainerHigh = raised.asColour,
        surfaceContainerHighest = highest.asColour,
        outline = outline.asColour,
        outlineVariant = line.asColour,
    )
}

private fun style(size: Int, line: Int, weight: Int) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), fontFeatureSettings = "tnum")

private val typography = Typography(
    headlineMedium = style(28, 34, 700),
    headlineSmall = style(24, 32, 500),
    titleLarge = style(20, 26, 700),
    titleMedium = style(16, 22, 600),
    bodyLarge = style(16, 24, 400),
    bodyMedium = style(14, 20, 400),
    labelLarge = style(14, 20, 600),
    labelMedium = style(12, 16, 600),
    bodySmall = style(12, 16, 400),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CardPotliTheme(look: Look, content: @Composable () -> Unit) {
    val isDark = when (look.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val activity = LocalActivity.current
    LaunchedEffect(isDark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }
    LaunchedEffect(look.appearance) {
        // Android remembers this, so that the empty window at the next start already has the right colour.
        val mode = when (look.appearance) {
            Appearance.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            Appearance.LIGHT -> UiModeManager.MODE_NIGHT_NO
            Appearance.DARK -> UiModeManager.MODE_NIGHT_YES
        }
        activity?.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    }
    MaterialTheme(colours(look.theme, isDark), shapes, typography, content)
}
