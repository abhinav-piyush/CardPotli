package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardExpiry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardLock
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.ExpiryStatus
import java.time.LocalDate

/** Width divided by height of a real card. */
const val CARD_SHAPE = 85.60f / 53.98f

private fun solid(rgb: Int) = Color(0xFF000000 or rgb.toLong())

/** The large name on a card: the bank, or whatever else the user filled in. */
val Card.title: String
    @Composable get() = bank.ifBlank {
        nickname.ifBlank { if (network == CardNetwork.UNKNOWN) stringResource(R.string.unnamed) else network.displayName }
    }

/** The nickname, if it says more than the [title]. */
val Card.subtitle: String
    @Composable get() = nickname.takeIf { it.isNotBlank() && it != title }.orEmpty()

internal val Card.fullName: String
    @Composable get() = listOf(title, subtitle).filter(String::isNotEmpty).joinToString(", ")

private val Card.networkAndKind: String
    @Composable get() = if (network == CardNetwork.UNKNOWN) {
        stringResource(if (kind == CardKind.CREDIT) R.string.credit else R.string.debit)
    } else {
        stringResource(if (kind == CardKind.CREDIT) R.string.network_credit else R.string.network_debit, network.displayName)
    }

internal val CardFace.status get() = expiry?.let { CardExpiry.status(it, LocalDate.now()) } ?: ExpiryStatus.VALID

/** The shape and thin light edge of both sides. */
@Composable
private fun CardSide(colour: Color, modifier: Modifier, picture: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier.fillMaxWidth().aspectRatio(CARD_SHAPE)
            // Kept as an image, so that a moving card is not drawn again for every frame.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clip(shape).background(colour).then(picture).border(1.dp, Color.White.copy(alpha = 0.2f), shape),
        content = content,
    )
}

/** The picture of a card without any text, for small copies of it. */
@Composable
fun CardPicture(colour: CardColour, modifier: Modifier = Modifier) {
    val design = colour.design
    Box(
        modifier.aspectRatio(CARD_SHAPE).clip(MaterialTheme.shapes.extraSmall).background(solid(colour.front))
            .drawBehind { onCard { design.picture(this) } }.border(1.dp, Color.White.copy(alpha = 0.25f), MaterialTheme.shapes.extraSmall),
    )
}

/**
 * The front of a card: the bank and nickname at the top, where they stay in view when another card covers the rest, and
 * marks for what is special about it. It never shows digits.
 */
@Composable
fun CardFront(card: Card, modifier: Modifier = Modifier, status: ExpiryStatus = ExpiryStatus.VALID) {
    val design = card.colour.design
    val cord = LocalCloth.current
    val isLocked = card.lock != null
    // With very large text, the names reach down to where the chip is.
    val hasChip = LocalDensity.current.fontScale < 1.5f
    val initial = if (card.colour == CardColour.INK) card.title.take(1) else ""
    val measurer = rememberTextMeasurer(0)
    CardSide(
        solid(card.colour.front),
        modifier,
        Modifier.drawWithCache {
            val letter = if (initial.isEmpty()) {
                null
            } else {
                measurer.measure(initial, TextStyle(Color(0xFF38373C), (size.width * 0.98f).toSp(), fontFamily = cardFont(800, 88)))
            }
            onDrawBehind {
                if (letter != null) drawText(letter, topLeft = Offset(size.width * 0.44f, size.height * 0.52f - letter.size.height / 2f))
                onCard {
                    design.picture(this)
                    if (hasChip) drawChip(design.goldChip)
                    if (isLocked) drawCord(cord)
                }
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth(if (isLocked) minOf(design.textWidth, 0.66f) else design.textWidth).padding(start = 16.dp, top = 10.dp),
        ) {
            Text(
                card.title,
                color = design.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = cardFont(design.weight, design.width), fontWeight = null),
            )
            Text(
                card.subtitle,
                color = design.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            if (status != ExpiryStatus.VALID) StatusNote(card, status)
            if (card.pinned) Mark(R.drawable.ic_card_pinned, R.string.pinned, design.rightInk)
            if (isLocked) {
                Mark(
                    R.drawable.ic_card_locked,
                    if (card.lock == CardLock.PIN) R.string.has_own_pin else R.string.has_own_password,
                    design.rightInk,
                )
            }
        }
        // The cord of a locked card runs through the right side.
        val isAtRight = design.networkAtRight && !isLocked
        Text(
            card.networkAndKind,
            Modifier.align(if (isAtRight) Alignment.BottomEnd else Alignment.BottomStart).padding(16.dp, 12.dp),
            color = if (isAtRight) design.rightInk else design.ink,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun Mark(icon: Int, label: Int, colour: Color) = Icon(painterResource(icon), stringResource(label), Modifier.size(20.dp), colour)

@Composable
private fun StatusNote(card: Card, status: ExpiryStatus) = Text(
    stringResource(if (status == ExpiryStatus.EXPIRED) R.string.expired else R.string.expires_soon),
    Modifier.background(Color.White, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp),
    color = solid(card.colour.back),
    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
)

/**
 * The back of a card. Until [secrets] are given it shows only the last four digits.
 *
 * @param onFit told whether all details fit. If not, the card shows a short version and the caller
 * shows [CardDetails] below it.
 */
@Composable
internal fun CardBack(face: CardFace, secrets: CardSecrets?, onFit: (Boolean) -> Unit) =
    CardSide(solid(face.card.colour.back), Modifier.semantics { isSensitiveData = true }) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            SubcomposeLayout(Modifier.fillMaxSize().clipToBounds()) { constraints ->
                val free = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
                var upper = subcompose("upper") { UpperBack(face, secrets) }.single().measure(free)
                var lower = subcompose("lower") { LowerBack(face, secrets) }.single().measure(free)
                val fits = upper.height + lower.height <= constraints.maxHeight
                onFit(fits)
                if (!fits) {
                    upper = subcompose("top") { BackTop(face.card) }.single().measure(free)
                    lower = subcompose("number") {
                        CardNumberText(face.card, secrets, Modifier.padding(16.dp).fillMaxWidth())
                    }.single().measure(free)
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    upper.place(0, 0)
                    lower.place(0, constraints.maxHeight - lower.height)
                }
            }
        }
    }

/** The bank, the network and the magnetic strip. */
@Composable
private fun BackTop(card: Card) = Column {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp)) {
        val style = MaterialTheme.typography.labelLarge
        Text(card.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
        Text(card.networkAndKind, style = style)
    }
    Spacer(Modifier.fillMaxWidth().height(36.dp).background(Color(0xFF0E0F10)))
}

@Composable
private fun UpperBack(face: CardFace, secrets: CardSecrets?) = Column {
    BackTop(face.card)
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().heightIn(min = 36.dp)
            .drawBehind { drawSignatureStrip() }.padding(horizontal = 10.dp, vertical = 5.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        val ink = Color(0xFF241D19)
        val holder = secrets?.holder.orEmpty()
        val name = stringResource(R.string.holder)
        Text(
            holder,
            Modifier.weight(1f).then(if (holder.isEmpty()) Modifier.clearAndSetSemantics {} else Modifier.spoken("$name, $holder")),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
        )
        secrets?.cvv?.let {
            val label = stringResource(R.string.cvv)
            Row(Modifier.spoken("$label, ${it.spelled}"), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text(label, color = Color(0xFF5B534D), style = MaterialTheme.typography.bodySmall)
                Text(it, color = ink, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun LowerBack(face: CardFace, secrets: CardSecrets?) =
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
        CardNumberText(face.card, secrets, Modifier.fillMaxWidth())
        val expiry = (secrets?.expiry ?: face.expiry)?.let(CardExpiry::format) ?: return@Column
        val label = stringResource(R.string.expires)
        Row(Modifier.padding(top = 2.dp).spoken("$label, $expiry"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(label, color = Color.White.copy(alpha = 0.84f), style = MaterialTheme.typography.bodyMedium)
            Text(expiry, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
        }
    }

/** What is known about the card apart from its number, for when it does not fit on it. Takes the text colour of the surface it is on. */
@Composable
internal fun CardDetails(face: CardFace, secrets: CardSecrets?) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (secrets?.expiry ?: face.expiry)?.let { Detail(R.string.expires, CardExpiry.format(it)) }
        secrets?.cvv?.let { Detail(R.string.cvv, it, spoken = it.spelled) }
        secrets?.holder?.ifBlank { null }?.let { Detail(R.string.holder, it) }
    }

/** A smaller copy of the front of a card, as a picture. */
@Composable
internal fun SmallCard(card: Card, modifier: Modifier = Modifier, status: ExpiryStatus = ExpiryStatus.VALID) =
    Box(modifier.fillMaxWidth(), Alignment.Center) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density * 0.7f, density.fontScale)) {
            CardFront(card, Modifier.width(340.dp).clearAndSetSemantics {}, status)
        }
    }

/** The whole number as large as the line allows, or dots and the last four digits while it is hidden. */
@Composable
private fun CardNumberText(card: Card, secrets: CardSecrets?, modifier: Modifier = Modifier) {
    val style = keyStyle.copy(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold)
    val spoken = if (secrets == null) {
        stringResource(R.string.number_ending, card.lastFour.spelled)
    } else {
        "${stringResource(R.string.number)}, ${secrets.number.spelled}"
    }
    Text(
        if (secrets == null) stringResource(R.string.ending_long, card.lastFour) else CardNumber.grouped(secrets.number),
        // Merging makes this a stop of its own for screen readers.
        modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        style = style,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(with(LocalDensity.current) { 12.dp.toSp() }, style.fontSize),
    )
}

@Composable
private fun Detail(label: Int, value: String, spoken: String = value) {
    val name = stringResource(label)
    Column(Modifier.spoken("$name, $spoken")) {
        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

private fun Modifier.spoken(text: String) = clearAndSetSemantics { contentDescription = text }

/** Spaces make a screen reader say each digit. */
private val String.spelled get() = toList().joinToString(" ")
