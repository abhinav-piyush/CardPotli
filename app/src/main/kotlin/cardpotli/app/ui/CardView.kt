package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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

/** The front of a card: only the bank and nickname, plus a note when it [status] is no longer fine. */
@Composable
fun CardFront(card: Card, modifier: Modifier = Modifier, status: ExpiryStatus = ExpiryStatus.VALID) {
    Column(
        modifier.fillMaxWidth().aspectRatio(CARD_SHAPE).background(card.colour.frontBrush, MaterialTheme.shapes.large).padding(20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(card.title, color = Color.White, style = MaterialTheme.typography.titleLarge)
        if (card.nickname != card.title) Text(card.nickname, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        if (status != ExpiryStatus.VALID) Text(status.name, color = Color.White)
    }
}
