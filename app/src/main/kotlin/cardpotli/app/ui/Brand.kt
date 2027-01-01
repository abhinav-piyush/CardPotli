package cardpotli.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cardpotli.app.R

/** What every page stands on: a very light gradient in the colour of the theme, with a few wide curves. */
@Composable
fun Backdrop() {
    val colours = MaterialTheme.colorScheme
    val base = colours.background
    val tint = colours.primaryContainer
    val line = colours.primary
    val isLight = base.luminance() > 0.5f
    // Kept as an image, because everything that moves is drawn on it again and again.
    val picture = Modifier.drawWithCache {
        val (width, height) = size
        val sky = Brush.linearGradient(
            0f to lerp(base, tint, if (isLight) 0.68f else 0.55f),
            0.45f to lerp(base, tint, if (isLight) 0.2f else 0.1f),
            1f to lerp(base, tint, if (isLight) 0.5f else 0.35f),
            start = Offset(width * 0.1f, 0f),
            end = Offset(width * 0.9f, height),
        )
        val far = Path().apply {
            moveTo(width, height * 0.05f)
            cubicTo(width * 0.62f, height * 0.05f, width * 0.74f, height * 0.2f, width * 0.42f, height * 0.25f)
            cubicTo(width * 0.14f, height * 0.29f, width * 0.14f, height * 0.4f, 0f, height * 0.42f)
            lineTo(0f, 0f)
            lineTo(width, 0f)
            close()
        }
        val near = Path().apply {
            moveTo(0f, height * 0.74f)
            cubicTo(width * 0.32f, height * 0.64f, width * 0.58f, height * 0.86f, width, height * 0.68f)
            lineTo(width, height)
            lineTo(0f, height)
            close()
        }
        val rim = Path().apply {
            moveTo(0f, height * 0.71f)
            cubicTo(width * 0.34f, height * 0.6f, width * 0.6f, height * 0.83f, width, height * 0.64f)
        }
        onDrawBehind {
            drawRect(sky)
            drawPath(far, if (isLight) Color.White else tint, if (isLight) 0.38f else 0.22f)
            drawPath(near, tint, if (isLight) 0.36f else 0.3f)
            drawPath(rim, line, if (isLight) 0.16f else 0.2f, Stroke(1.dp.toPx()))
        }
    }
    Spacer(Modifier.fillMaxSize().offscreen().then(picture))
}

/** The app's sign: a small potli. */
@Composable
fun PotliIcon(modifier: Modifier = Modifier, cloth: ClothColours = LocalCloth.current, isTicked: Boolean = false) = Canvas(modifier) {
    scale(size.width / 48f, Offset.Zero) { drawPouch(cloth, isTicked) }
}

private fun DrawScope.drawPouch(cloth: ClothColours, isTicked: Boolean) {
    drawPath(pouchTop, cloth.dark)
    val shades = listOf(lerp(cloth.cloth, Color.White, 0.16f), cloth.cloth, cloth.dark)
    drawPath(pouchBody, Brush.linearGradient(shades, Offset(8f, 18f), Offset(40f, 52f)))
    drawLine(cloth.cord, Offset(17f, 18.5f), Offset(31f, 18.5f), 3f, StrokeCap.Round)
    if (isTicked) drawPath(pouchTick, Color.White, style = Stroke(3f, cap = StrokeCap.Round))
}

/** On a square of 48 by 48. */
private val pouchTop = Path().apply {
    moveTo(18f, 19f)
    quadraticTo(17f, 12f, 12f, 6f)
    quadraticTo(15.5f, 2.5f, 18f, 5f)
    quadraticTo(21f, 1.5f, 24f, 4.5f)
    quadraticTo(27f, 1.5f, 30f, 5f)
    quadraticTo(32.5f, 2.5f, 36f, 6f)
    quadraticTo(31f, 12f, 30f, 19f)
    close()
}
private val pouchBody = Path().apply {
    moveTo(18f, 18.5f)
    cubicTo(8f, 24f, 3f, 32f, 3f, 39f)
    cubicTo(3f, 46f, 10f, 47f, 24f, 47f)
    cubicTo(38f, 47f, 45f, 46f, 45f, 39f)
    cubicTo(45f, 32f, 40f, 24f, 30f, 18.5f)
    close()
}
private val pouchTick = Path().apply {
    moveTo(18f, 34f)
    lineTo(22.5f, 38.5f)
    lineTo(31f, 29.5f)
}

/** The sign and the name of the app. */
@Composable
fun Brand(modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    PotliIcon(Modifier.size(28.dp))
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
}

/**
 * The top of a main screen: the app's name, and below it the [title] with a [subtitle]. Everything has the same height
 * when a card is out, so that nothing jumps.
 *
 * @param afterSubtitle stands right behind the subtitle
 * @param actions stand at the right of the title
 */
@Composable
fun Header(
    title: String,
    subtitle: String,
    onLock: () -> Unit,
    onBack: (() -> Unit)? = null,
    afterSubtitle: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val potli = LocalPotli.current
    val appears = Modifier.graphicsLayer {
        // The header comes after the first cards have left the potli.
        val part = ((potli.reveal - 0.5f) / 0.35f).coerceIn(0f, 1f)
        alpha = part
        translationY = (1 - part) * -12.dp.toPx()
    }
    if (isLowScreen()) {
        return Box(appears) {
            TopBar(title, onBack, subtitle) {
                actions()
                LockAction(onLock)
            }
        }
    }
    Column(appears.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = if (onBack == null) ScreenMargin else 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) RoundAction(R.drawable.ic_back, stringResource(R.string.back), onBack)
            Brand(Modifier.weight(1f).padding(start = if (onBack == null) 0.dp else 8.dp))
            LockAction(onLock)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = ScreenMargin, end = ScreenMargin, top = 4.dp, bottom = 16.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    title,
                    Modifier.semantics { heading() },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineMedium,
                )
                Row(Modifier.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subtitle,
                        Modifier.weight(1f, fill = false),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    afterSubtitle()
                }
            }
            actions()
        }
    }
}
