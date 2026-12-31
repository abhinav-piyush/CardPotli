package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.ExpiryStatus

/** Width divided by height of a real card. */
const val CARD_SHAPE = 85.60f / 53.98f

val CardColour.frontBrush get() = gradient(front)
val CardColour.backBrush get() = gradient(back)

private fun gradient(colours: Pair<Int, Int>) = Brush.linearGradient(colours.toList().map { Color(0xFF000000 or it.toLong()) })

/** The large name on a card: the bank, or whatever else the user filled in. */
val Card.title: String
    @Composable get() = bank.ifBlank {
        nickname.ifBlank { if (network == CardNetwork.UNKNOWN) stringResource(R.string.unnamed) else network.displayName }
    }

/** The front of a card: only the bank and nickname, plus a note when its [status] is no longer fine. */
@Composable
fun CardFront(card: Card, modifier: Modifier = Modifier, status: ExpiryStatus = ExpiryStatus.VALID) =
    CardSide(card.colour.frontBrush, modifier) {
        Column(Modifier.padding(22.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_card_chip), null, Modifier.size(36.dp, 28.dp))
                Row(Modifier.weight(1f)) {}
                if (card.pinned) Icon(painterResource(R.drawable.ic_card_pin), stringResource(R.string.pinned), Modifier.size(20.dp))
                if (status != ExpiryStatus.VALID) StatusNote(card, status)
            }
            // Narrow enough to stay clear of the circles, where white text would be hard to read.
            Column(Modifier.weight(1f).fillMaxWidth(0.72f), Arrangement.aligned(BiasAlignment.Vertical(0.35f))) {
                Text(
                    card.title,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.nickname.isNotBlank() && card.nickname != card.title) {
                    Text(card.nickname, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

@Composable
private fun StatusNote(card: Card, status: ExpiryStatus) = Text(
    stringResource(if (status == ExpiryStatus.EXPIRED) R.string.expired else R.string.expires_soon),
    Modifier.background(Color.White, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    color = Color(0xFF000000 or card.colour.back.first.toLong()),
    style = MaterialTheme.typography.labelMedium,
)

/** What both sides of a card share: its shape, thin light border and soft circles, with everything on it in white. */
@Composable
internal fun CardSide(brush: Brush, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            modifier.fillMaxWidth().aspectRatio(CARD_SHAPE).clip(shape).background(brush).drawBehind {
                drawCircle(Color.White, size.width * 0.28f, Offset(size.width * 0.97f, size.height * 1.1f), alpha = 0.2f)
                drawCircle(
                    Color.White,
                    size.width * 0.295f,
                    Offset(size.width * 0.81f, size.height * 0.965f),
                    alpha = 0.14f,
                    style = Stroke(1.dp.toPx()),
                )
            }.border(1.dp, Color.White.copy(alpha = 0.28f), shape),
            content = content,
        )
    }
}
