package cardpotli.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Colours and contrast ratios: docs/research/04-nfc-hardening-ui.md, part C4.
private val light = lightColorScheme(
    primary = Color(0xFF0B6E4F),
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF1F1F1F),
    surface = Color.White,
    onSurface = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFFF7F7F5),
    onSurfaceVariant = Color(0xFF6A6A6A),
    outline = Color(0xFF8A8A86),
    outlineVariant = Color(0xFFE6E6E2),
    error = Color(0xFFB3261E),
)

private val dark = darkColorScheme(
    primary = Color(0xFF6FD6AE),
    onPrimary = Color(0xFF06281C),
    background = Color(0xFF121212),
    onBackground = Color(0xFFF2F2EF),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFF2F2EF),
    surfaceContainerHigh = Color(0xFF1D1D1C),
    onSurfaceVariant = Color(0xFFA8A8A3),
    outline = Color(0xFF777772),
    outlineVariant = Color(0xFF2C2C2A),
    error = Color(0xFFFFB4AB),
)

private fun style(size: Int, line: Int, weight: Int) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), fontFeatureSettings = "tnum")

private val typography = Typography(
    headlineMedium = style(28, 34, 600),
    headlineSmall = style(24, 32, 500),
    titleLarge = style(18, 24, 600),
    titleMedium = style(16, 20, 600),
    bodyLarge = style(16, 24, 400),
    bodyMedium = style(14, 20, 400),
    labelLarge = style(14, 20, 500),
    bodySmall = style(12, 16, 400),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CardPotliTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) dark else light, shapes, typography, content)
}
