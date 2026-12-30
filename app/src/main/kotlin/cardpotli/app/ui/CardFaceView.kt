package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardExpiry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.ExpiryStatus
import java.time.LocalDate

/** Width divided by height of a real card. */
private const val CARD_SHAPE = 85.60f / 53.98f

val CardColour.asColor get() = Color(0xFF000000 or rgb.toLong())

/** What to call the card when it has no nickname. */
val Card.title: String
    @Composable get() = nickname.ifBlank {
        bank.ifBlank { if (network == CardNetwork.UNKNOWN) stringResource(R.string.unnamed) else network.displayName }
    }

/**
 * A card in our own neutral design, without bank or network logos.
 *
 * @param inStack puts the last digits in the top row, the only part a covered card shows
 */
@Composable
fun CardFaceView(face: CardFace, modifier: Modifier = Modifier, inStack: Boolean = false, onClick: (() -> Unit)? = null) {
    val card = face.card
    val shape = MaterialTheme.shapes.medium
    val network = card.network.displayName.takeIf { card.network != CardNetwork.UNKNOWN && it != card.title }.orEmpty()
    val expiry = expiryText(face)
    val spoken = listOfNotNull(
        listOf(card.title, card.bank, network).filter(String::isNotEmpty).distinct().joinToString(),
        stringResource(R.string.ending_spoken, card.lastFour.toList().joinToString(" ")),
        expiry,
        if (card.pinned) stringResource(R.string.pinned_spoken) else null,
    ).joinToString()
    val outline = if (isSystemInDarkTheme()) Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), shape) else Modifier.shadow(6.dp, shape)
    Box(
        modifier.fillMaxWidth().aspectRatio(CARD_SHAPE).then(outline).background(card.colour.asColor, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TwoLines(card.title, if (card.bank == card.title) "" else card.bank, Modifier.weight(1f))
                val isExpired = face.expiry?.let { CardExpiry.status(it, LocalDate.now()) } == ExpiryStatus.EXPIRED
                val ending = stringResource(if (isExpired) R.string.ending_expired else R.string.ending, card.lastFour)
                TwoLines(network, if (inStack) ending else "", alignment = Alignment.End)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val kind = stringResource(if (card.kind == CardKind.CREDIT) R.string.credit else R.string.debit)
                if (inStack) {
                    Text(kind, Modifier.weight(1f), Color.White, style = MaterialTheme.typography.bodySmall)
                } else {
                    TwoLines(stringResource(R.string.ending_long, card.lastFour), kind, Modifier.weight(1f))
                }
                if (expiry != null) Text(expiry, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun expiryText(face: CardFace): String? {
    val expiry = face.expiry ?: return null
    val text = when (CardExpiry.status(expiry, LocalDate.now())) {
        ExpiryStatus.VALID -> R.string.expires
        ExpiryStatus.EXPIRES_SOON -> R.string.expires_soon
        ExpiryStatus.EXPIRED -> R.string.expired
    }
    return stringResource(text, CardExpiry.format(expiry))
}

@Composable
private fun TwoLines(first: String, second: String, modifier: Modifier = Modifier, alignment: Alignment.Horizontal = Alignment.Start) {
    Column(modifier, horizontalAlignment = alignment) {
        Text(first, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(second, color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
