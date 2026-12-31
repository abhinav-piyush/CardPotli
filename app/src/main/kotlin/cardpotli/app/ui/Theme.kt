package cardpotli.app.ui

import android.app.UiModeManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import cardpotli.app.AppTheme
import cardpotli.app.Appearance
import cardpotli.app.Look
import cardpotli.app.R

/**
 * The colours of one theme, light or dark. Text, [muted] and [accent] reach a contrast of 4.5:1 on every surface they are
 * used on, [outline] reaches 3:1, and white text reaches 4.5:1 on the [cloth].
 */
private class Palette(
    val background: Long,
    val raised: Long,
    val highest: Long,
    val text: Long,
    val muted: Long,
    val line: Long,
    val outline: Long,
    val accent: Long,
    val accentSoft: Long,
    val cloth: Long,
    val clothDark: Long,
)

private val light = mapOf(
    AppTheme.MINT to
        Palette(0xFBFDFC, 0xEDF4F0, 0xDFEBE4, 0x17251D, 0x5B665E, 0xE1E9E4, 0x748078, 0x027A54, 0xD8EBE1, 0x027A54, 0x015E40),
    AppTheme.INDIGO to
        Palette(0xFCFCFE, 0xF0F0F8, 0xE4E4F2, 0x1D1D31, 0x606074, 0xE5E5F0, 0x77778D, 0x5A59D4, 0xE2E2F9, 0x5A59D4, 0x4342B0),
    AppTheme.CORAL to
        Palette(0xFDFCFB, 0xF7F0EB, 0xF1E3DA, 0x2C201B, 0x705E55, 0xEDE4DE, 0x8C786F, 0xB84702, 0xF9E0D0, 0xB84702, 0x913700),
    AppTheme.TEAL to
        Palette(0xFBFDFD, 0xECF4F6, 0xDDECF0, 0x15262B, 0x57676E, 0xDFE9EC, 0x71838A, 0x03768A, 0xD5EBF0, 0x03768A, 0x025969),
)

private val dark = mapOf(
    AppTheme.MINT to
        Palette(0x0C1210, 0x1A231F, 0x26322C, 0xF0F6F1, 0xA0AEA5, 0x2A3831, 0x6B7B71, 0x55C99A, 0x173A2D, 0x0B5C43, 0x07412F),
    AppTheme.INDIGO to
        Palette(0x0F0F17, 0x1D1D2B, 0x2A2A3E, 0xF2F1FF, 0xA6A5BE, 0x2E2E44, 0x73738C, 0x9F9DFF, 0x2A294F, 0x403FA6, 0x2D2C7D),
    AppTheme.CORAL to
        Palette(0x130F0D, 0x251C18, 0x35271F, 0xFFF3ED, 0xBCA69C, 0x3A2A22, 0x836F66, 0xFF9A61, 0x45281B, 0x933A02, 0x6A2800),
    AppTheme.TEAL to
        Palette(0x0B1214, 0x18252A, 0x23363C, 0xEEF8FA, 0x9FB2B7, 0x293E45, 0x697E84, 0x41C2D4, 0x143B44, 0x045B6A, 0x02404B),
)

private val Long.asColour get() = Color(0xFF000000 or this)

/** The theme's main colour, for showing the choice in Settings. */
fun AppTheme.cloth(isDark: Boolean) = (if (isDark) dark else light).getValue(this).run { ClothColours(cloth.asColour, clothDark.asColour) }

/** The cloth at the bottom of every screen, and the cord that ties it. */
@Immutable
class ClothColours(val cloth: Color, val dark: Color) {
    val cord = Color(0xFFFFC23C)
    val cordDark = Color(0xFFB97A10)
}

val LocalCloth = staticCompositionLocalOf { AppTheme.MINT.cloth(isDark = false) }

/** The lower edge of a button uses `inversePrimary`, which nothing else in the app needs. */
private fun Color.edge() = lerp(this, Color.Black, 0.27f)

private fun colours(palette: Palette, isDark: Boolean): ColorScheme = with(palette) {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val onAccent = if (isDark) background.asColour else Color.White
    base.copy(
        primary = accent.asColour,
        onPrimary = onAccent,
        primaryContainer = accentSoft.asColour,
        onPrimaryContainer = accent.asColour,
        inversePrimary = accent.asColour.edge(),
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
        surface = background.asColour,
        onSurface = text.asColour,
        surfaceVariant = highest.asColour,
        onSurfaceVariant = muted.asColour,
        surfaceTint = Color.Transparent,
        inverseSurface = text.asColour,
        inverseOnSurface = background.asColour,
        surfaceDim = background.asColour,
        surfaceBright = background.asColour,
        surfaceContainerLowest = background.asColour,
        surfaceContainerLow = background.asColour,
        surfaceContainer = raised.asColour,
        surfaceContainerHigh = raised.asColour,
        surfaceContainerHighest = highest.asColour,
        outline = outline.asColour,
        outlineVariant = line.asColour,
    )
}

/** The same parts on the cloth: white text and buttons, whatever the theme. */
private fun ClothColours.scheme(): ColorScheme {
    val raised = lerp(cloth, Color.White, 0.14f)
    val quiet = lerp(cloth, Color.White, 0.86f)
    return darkColorScheme(
        primary = Color.White,
        onPrimary = dark,
        primaryContainer = raised,
        onPrimaryContainer = Color.White,
        inversePrimary = lerp(cloth, Color.White, 0.62f),
        secondaryContainer = raised,
        onSecondaryContainer = Color.White,
        background = cloth,
        onBackground = Color.White,
        surface = cloth,
        onSurface = Color.White,
        surfaceVariant = raised,
        onSurfaceVariant = quiet,
        surfaceContainerHigh = lerp(cloth, dark, 0.5f), // Dark enough for white text.
        surfaceContainerHighest = raised,
        outline = quiet,
        outlineVariant = dark,
        error = Color(0xFFFFE08A),
    )
}

/** Everything inside this stands on the cloth. */
@Composable
fun OnCloth(content: @Composable () -> Unit) {
    val cloth = LocalCloth.current
    val scheme = remember(cloth) { cloth.scheme() }
    MaterialTheme(scheme) { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) }
}

/** Anek Latin at the given weight (400 to 800) and width (75 to 125). One font file has all of them. */
private fun font(weight: Int, width: Int = 100) = Font(
    R.font.anek_latin,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width.toFloat())),
)

private val anek = FontFamily(listOf(400, 450, 500, 550, 600, 700).map { font(it) })
private val cardFonts = mutableMapOf<Pair<Int, Int>, FontFamily>()

/** The lettering of a card. Each design has its own. */
internal fun cardFont(weight: Int, width: Int): FontFamily = cardFonts.getOrPut(weight to width) { FontFamily(font(weight, width)) }

private fun style(size: Int, line: Int, weight: Int) = TextStyle(
    fontFamily = anek,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    fontFeatureSettings = "tnum",
)

/** Digits on the keypad and in a recovery code. */
internal val keyStyle = style(28, 34, 500)

private val typography = Typography(
    headlineMedium = style(24, 30, 700),
    headlineSmall = style(20, 26, 700),
    titleLarge = style(20, 26, 700),
    titleMedium = style(17, 22, 700),
    bodyLarge = style(16, 22, 500),
    bodyMedium = style(14, 19, 450),
    bodySmall = style(12, 16, 500),
    labelLarge = style(14, 18, 600),
    labelMedium = style(12, 16, 550),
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
    val isLow = isLowScreen()
    LaunchedEffect(isDark, isLow) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !isDark
            // The cloth is behind it, or at the side when the screen is low.
            isAppearanceLightNavigationBars = !isDark && isLow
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
    val scheme = remember(look.theme, isDark) { colours((if (isDark) dark else light).getValue(look.theme), isDark) }
    val cloth = remember(look.theme, isDark) { look.theme.cloth(isDark) }
    MaterialTheme(scheme, shapes, typography) {
        CompositionLocalProvider(LocalCloth provides cloth, LocalContentColor provides scheme.onBackground, content = content)
    }
}
