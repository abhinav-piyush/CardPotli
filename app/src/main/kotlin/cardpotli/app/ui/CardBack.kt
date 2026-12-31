package cardpotli.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardExpiry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets

/**
 * The back of a card. Until [secrets] are given it shows only the last four digits.
 *
 * @param onFit told whether all details fit. If not, the card shows a short version and the caller
 * shows [CardDetails] below it.
 */
@Composable
internal fun CardBack(face: CardFace, secrets: CardSecrets?, onShow: () -> Unit, onFit: (Boolean) -> Unit) =
    CardSide(face.card.colour.backBrush, Modifier.semantics { isSensitiveData = true }) {
        Spacer(Modifier.fillMaxHeight(0.075f))
        Spacer(Modifier.fillMaxWidth().fillMaxHeight(0.13f).background(Color.Black.copy(alpha = 0.32f)))
        AllOrShort(
            onFit,
            all = {
                BackContent(face, secrets != null, onShow) { CardDetails(face, secrets) }
            },
            short = {
                BackContent(face, secrets != null, onShow, maxLines = 1) {
                    if (secrets == null) MaskedNumber(face.card) else FullNumber(secrets.number, onOneLine = true)
                }
            },
        )
    }

@Composable
private fun BackContent(
    face: CardFace,
    isShown: Boolean,
    onShow: () -> Unit,
    maxLines: Int = Int.MAX_VALUE,
    details: @Composable () -> Unit,
) = Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 8.dp), Arrangement.SpaceBetween) {
    Text(face.card.fullName, style = MaterialTheme.typography.titleMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    Box(Modifier.padding(vertical = 4.dp)) { details() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ShowButton(isShown, onShow)
        Text(
            face.card.networkAndKind,
            Modifier.weight(1f).padding(start = 12.dp),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun ShowButton(isShown: Boolean, onClick: () -> Unit) = Button(
    onClick,
    shape = MaterialTheme.shapes.extraSmall,
    colors = ButtonDefaults.buttonColors(Color.White.copy(alpha = 0.16f), Color.White),
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
    contentPadding = PaddingValues(horizontal = 14.dp),
) {
    Icon(painterResource(if (isShown) R.drawable.ic_card_hide else R.drawable.ic_card_show), null, Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(stringResource(if (isShown) R.string.hide else R.string.show))
}

/** The number, and what else is known about the card. Takes the text colour of the surface it is on. */
@Composable
internal fun CardDetails(face: CardFace, secrets: CardSecrets?) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (secrets == null) MaskedNumber(face.card) else FullNumber(secrets.number)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (secrets?.expiry ?: face.expiry)?.let { Detail(R.string.expires, CardExpiry.format(it)) }
        secrets?.cvv?.let { Detail(R.string.cvv, it, spoken = it.spelled) }
        secrets?.holder?.ifBlank { null }?.let { Detail(R.string.holder, it) }
    }
}

private val numberStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun MaskedNumber(card: Card) {
    val spoken = stringResource(R.string.number_ending, card.lastFour.spelled)
    Text(stringResource(R.string.ending_long, card.lastFour), Modifier.semantics { contentDescription = spoken }, style = numberStyle)
}

@Composable
private fun FullNumber(number: String, onOneLine: Boolean = false) {
    val spoken = "${stringResource(R.string.number)}, ${number.spelled}"
    // Merging makes this a stop of its own for screen readers.
    Text(
        CardNumber.grouped(number),
        Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        style = numberStyle,
        maxLines = if (onOneLine) 1 else Int.MAX_VALUE,
        autoSize = if (onOneLine) TextAutoSize.StepBased(with(LocalDensity.current) { 12.dp.toSp() }, numberStyle.fontSize) else null,
    )
}

@Composable
private fun Detail(label: Int, value: String, spoken: String = value) {
    val name = stringResource(label)
    Column(Modifier.clearAndSetSemantics { contentDescription = "$name, $spoken" }) {
        Text(name, color = LocalContentColor.current.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

/** Spaces make a screen reader say each digit. */
private val String.spelled get() = toList().joinToString(" ")

internal val Card.fullName: String
    @Composable get() = title.let { if (nickname.isBlank() || nickname == it) it else "$it · $nickname" }

private val Card.networkAndKind: String
    @Composable get() = stringResource(if (kind == CardKind.CREDIT) R.string.credit else R.string.debit)
        .let { if (network == CardNetwork.UNKNOWN) it else "${network.displayName} · $it" }

/** Shows [all] if it fits without cutting anything off, and [short] if not. */
@Composable
private fun AllOrShort(onFit: (Boolean) -> Unit, all: @Composable () -> Unit, short: @Composable () -> Unit) =
    SubcomposeLayout { constraints ->
        val whole = subcompose(true, all).single()
        val fits = whole.maxIntrinsicHeight(constraints.maxWidth) <= constraints.maxHeight
        onFit(fits)
        val placeable = (if (fits) whole else subcompose(false, short).single()).measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
