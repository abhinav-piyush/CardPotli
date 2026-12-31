package cardpotli.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import cardpotli.app.CardFace
import cardpotli.app.R
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val NEIGHBOUR_SIZE = 0.88f

/**
 * The cards side by side. A tap turns the one in the middle over.
 *
 * @param below what belongs to the card that is out
 * @param onFront told which card is in the middle
 */
@Composable
internal fun CardCarousel(
    faces: List<CardFace>,
    out: OpenCard,
    padding: PaddingValues,
    startAt: String?,
    onFront: (String) -> Unit,
    below: @Composable () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // The pager asks for the size and the keys at different moments, and both must come from the same list.
    val latest by rememberUpdatedState(faces)
    val pager = rememberPagerState(faces.indexOfFirst { it.card.id == startAt }.coerceAtLeast(0)) { latest.size }
    // Taken from the last layout, because page numbers are out of step with the list for a moment after it changes.
    val frontId by remember(pager) {
        derivedStateOf { pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == pager.currentPage }?.key }
    }
    val front = faces.firstOrNull { it.card.id == frontId } ?: faces[pager.currentPage.coerceAtMost(faces.lastIndex)]
    LaunchedEffect(front.card.id) {
        onFront(front.card.id)
        if (out.isOut && out.id != front.card.id) out.putBack()
    }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }
    val scope = rememberCoroutineScope()
    val showsBelow = out.id == front.card.id && !out.needsItsLock(front.card)

    val cards: @Composable (Dp, Dp) -> Unit = { width, cardWidth ->
        Carousel(pager, width, cardWidth, keyOf = { latest[it].card.id }) { page ->
            val face = faces[page]
            val card = face.card
            val isFront = card.id == front.card.id
            val isThis = out.id == card.id
            val touches = remember { MutableInteractionSource() }
            val label = stringResource(if (isThis) R.string.put_back else R.string.open_card)
            Box(
                Modifier.clickable(touches, indication = null, onClickLabel = label) {
                    when {
                        isThis -> out.putBack()
                        isFront -> out.take(card)
                        else -> scope.launch { pager.animateScrollToPage(page) }
                    }
                }.then(if (isFront) Modifier.stepActions(pager) else Modifier.clearAndSetSemantics {}),
            ) {
                TurningCard(
                    isTurned = isThis && !out.needsItsLock(card),
                    touches,
                    front = { CardFront(card, status = face.status) },
                    back = { CardBack(face, if (isThis) out.secrets else null) { if (isThis) out.detailsFit = it } },
                )
            }
        }
        if (faces.size > 1 && !out.isOut) {
            Text(
                stringResource(R.string.position, pager.currentPage + 1, pager.pageCount),
                Modifier.width(width).padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
    if (isLowScreen()) {
        Row(Modifier.fillMaxSize()) {
            val width = this@BoxWithConstraints.maxWidth * 0.56f
            Column { cards(width, min(width * 0.86f, (this@BoxWithConstraints.maxHeight - 56.dp) * CARD_SHAPE)) }
            if (showsBelow) Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(end = ScreenMargin).rise()) { below() }
        }
    } else {
        val room = maxHeight
        val width = maxWidth
        // In the middle of the free space, and at the top once it is out.
        val height by animateFloatAsState(if (out.isOut) 0f else 1f, spring(dampingRatio = 0.85f, stiffness = 340f), label = "height")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            val cardWidth = min(width * 0.82f, 440.dp)
            val free = (room - padding.calculateBottomPadding() - cardWidth / CARD_SHAPE - 48.dp).coerceAtLeast(0.dp)
            Spacer(Modifier.height((free * 0.42f * height).coerceAtLeast(0.dp)))
            cards(width, cardWidth)
            if (showsBelow) Box(Modifier.padding(horizontal = ScreenMargin, vertical = 12.dp).rise()) { below() }
            Spacer(Modifier.height(padding.calculateBottomPadding()))
        }
    }
}

/** The next and previous card for screen readers and switches, which cannot swipe. */
@Composable
private fun Modifier.stepActions(pager: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val next = stringResource(R.string.next_card)
    val previous = stringResource(R.string.previous_card)
    fun step(label: String, by: Int) = CustomAccessibilityAction(label) {
        // Counts from where the cards are heading, so that quick steps add up.
        scope.launch { pager.animateScrollToPage((pager.targetPage + by).coerceIn(0, pager.pageCount - 1)) }
        true
    }
    return semantics {
        customActions = buildList {
            if (pager.currentPage < pager.pageCount - 1) add(step(next, 1))
            if (pager.currentPage > 0) add(step(previous, -1))
        }
    }
}

/** The front card in the middle, with its neighbours at the sides, smaller and dimmed. */
@Composable
private fun Carousel(pager: PagerState, width: Dp, cardWidth: Dp, keyOf: (Int) -> Any, card: @Composable (Int) -> Unit) {
    // Grows when the carousel appears, so that the cards slide out from behind the front one.
    val spread = remember { Animatable(0f) }
    LaunchedEffect(spread) { spread.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    val background = MaterialTheme.colorScheme.background
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    HorizontalPager(
        pager,
        Modifier.width(width),
        contentPadding = PaddingValues(horizontal = (width - cardWidth) / 2),
        beyondViewportPageCount = 1,
        // A fast swipe may pass several cards.
        flingBehavior = PagerDefaults.flingBehavior(pager, PagerSnapDistance.atMost(6), snapPositionalThreshold = 0.35f),
        key = keyOf,
    ) { page ->
        Box(
            Modifier.fillMaxWidth().graphicsLayer {
                val distance = pager.getOffsetDistanceInPages(page)
                val away = abs(distance).coerceAtMost(1f)
                scaleX = 1 - (1 - NEIGHBOUR_SIZE) * away
                scaleY = scaleX
                // Closes most of the gap that the smaller size leaves.
                val gap = size.width * (1 - NEIGHBOUR_SIZE) / 2 - 12.dp.toPx()
                translationX = -direction * (sign(distance) * away * gap + distance * size.width * (1 - spread.value))
            }.dimmed(background) { 0.4f * abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f) },
        ) { card(page) }
    }
}

/** Covers a card with the [background] colour. Transparency would show the cards behind it. */
private fun Modifier.dimmed(background: Color, amount: () -> Float) = drawWithContent {
    drawContent()
    drawRoundRect(background, cornerRadius = CornerRadius(16.dp.toPx()), alpha = amount())
}
