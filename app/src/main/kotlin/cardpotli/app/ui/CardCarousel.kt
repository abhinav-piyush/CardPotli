package cardpotli.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.util.lerp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** How much smaller the cards beside the front one are, and how far they are turned away, in degrees. */
private const val NEIGHBOUR_SIZE = 0.86f
private const val NEIGHBOUR_TURN = 32f

/** So many of the small cards are in view at once. */
private const val SMALL_CARDS_IN_VIEW = 5.5f

/**
 * The cards side by side, with small ones below to find and pick one quickly. A tap turns the one in the middle over.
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
    val potli = LocalPotli.current
    val showsBelow = out.id == front.card.id && !out.needsItsLock(front.card)

    val cards: @Composable (Dp, Dp) -> Unit = { width, cardWidth ->
        Carousel(pager, width, cardWidth, keyOf = { latest[it].card.id }) { page ->
            val face = faces[page]
            val card = face.card
            val isFront = card.id == front.card.id
            val isThis = out.id == card.id
            val touches = remember { MutableInteractionSource() }
            val label = stringResource(if (isThis) R.string.put_back else R.string.open_card)
            val position = stringResource(R.string.position, page + 1, faces.size)
            Box(
                Modifier.clickable(touches, indication = null, onClickLabel = label) {
                    when {
                        isThis -> out.putBack()
                        isFront -> out.take(card)
                        else -> scope.launch { pager.animateScrollToPage(page) }
                    }
                }.then(
                    if (isFront) {
                        Modifier.stepActions(pager).semantics { if (!isThis) stateDescription = position }
                    } else {
                        Modifier.clearAndSetSemantics {}
                    },
                ),
            ) {
                TurningCard(
                    isTurned = isThis && !out.needsItsLock(card),
                    touches,
                    front = { CardFront(card, status = face.status) },
                    back = { CardBack(face, if (isThis) out.secrets else null) { if (isThis) out.detailsFit = it } },
                )
            }
        }
    }
    val smallCards: @Composable () -> Unit = {
        if (faces.size > 1 && !out.isOut) {
            SmallCards(faces, front.card.id) { scope.launch { pager.animateScrollToPage(it) } }
        }
    }
    if (isLowScreen()) {
        Row(Modifier.fillMaxSize()) {
            val width = this@BoxWithConstraints.maxWidth * if (showsBelow) 0.56f else 1f
            // Half of it is enough: the small cards only have to stay clear of the phone's gesture handle.
            val room = this@BoxWithConstraints.maxHeight - padding.calculateBottomPadding() / 2
            Column(Modifier.width(width)) {
                cards(width, min(width * 0.86f, (room - if (out.isOut) 24.dp else 112.dp) * CARD_SHAPE))
                smallCards()
            }
            if (showsBelow) Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(end = ScreenMargin).rise()) { below() }
        }
    } else {
        val room = maxHeight - padding.calculateBottomPadding()
        val width = maxWidth
        // In the middle of the free space, and at the top once it is out.
        val height by animateFloatAsState(if (out.isOut) 0f else 1f, spring(dampingRatio = 0.85f, stiffness = 340f), label = "height")
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                val flown = potli.flown(0)
                translationY = (1 - flown) * size.height * 0.5f
                scaleX = lerp(0.6f, 1f, flown)
                scaleY = scaleX
            }.verticalScroll(rememberScrollState()),
        ) {
            val cardWidth = min(width * 0.77f, 420.dp)
            val free = (room - cardWidth / CARD_SHAPE - 130.dp).coerceAtLeast(0.dp)
            Spacer(Modifier.height((free * 0.36f * height).coerceAtLeast(0.dp)))
            cards(width, cardWidth)
            smallCards()
            if (showsBelow) Box(Modifier.padding(horizontal = (width - cardWidth) / 2).rise()) { below() }
            Spacer(Modifier.height(padding.calculateBottomPadding()))
        }
    }
}

/** A row of small cards with their names. The one of the [selected] card stays in the middle. */
@Composable
private fun SmallCards(faces: List<CardFace>, selected: String, onSelect: (Int) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp).rise()) {
        val gap = 12.dp
        // With large letters fewer fit, or the names would break in the middle of a word.
        val inView = SMALL_CARDS_IN_VIEW / LocalDensity.current.fontScale.coerceIn(1f, 1.8f)
        val isLow = isLowScreen()
        val size = min((maxWidth - ScreenMargin) / inView - gap, if (isLow) 80.dp else 120.dp)
        val row = rememberLazyListState()
        val index = faces.indexOfFirst { it.card.id == selected }.coerceAtLeast(0)
        val middle = with(LocalDensity.current) { ((maxWidth - size) / 2 - ScreenMargin).roundToPx() }
        LaunchedEffect(index) { row.animateScrollToItem(index, -middle) }
        LazyRow(
            Modifier.fillMaxWidth().selectableGroup(),
            row,
            PaddingValues(horizontal = ScreenMargin),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            itemsIndexed(faces, { _, face -> face.card.id }) { place, face ->
                SmallCardChoice(face.card, face.card.id == selected, !isLow, Modifier.width(size)) { onSelect(place) }
            }
        }
    }

@Composable
private fun SmallCardChoice(card: Card, isSelected: Boolean, showsName: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val lift by animateFloatAsState(if (isSelected) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "lift")
    val name = card.fullName
    Column(
        modifier.selectable(isSelected, null, null, role = Role.RadioButton, onClick = onClick).padding(vertical = 10.dp)
            .clearAndSetSemantics {
                contentDescription = name
                this.selected = isSelected
                role = Role.RadioButton
                onClick {
                    onClick()
                    true
                }
            },
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        CardPicture(
            card.colour,
            Modifier.graphicsLayer {
                translationY = -3.dp.toPx() * lift
                scaleX = 1 + 0.06f * lift
                scaleY = scaleX
            }.drawBehind {
                // A ring around the one in front.
                val space = 3.5.dp.toPx()
                val ring = Size(size.width + 2 * space, size.height + 2 * space)
                val alpha = lift.coerceIn(0f, 1f)
                drawRoundRect(colours.primary, Offset(-space, -space), ring, CornerRadius(10.dp.toPx()), Stroke(2.dp.toPx()), alpha)
            }.fillMaxWidth(),
            corner = 7.dp,
        )
        if (!showsName) return@Column
        Text(
            card.subtitle.ifEmpty { card.title },
            color = if (isSelected) colours.onBackground else colours.onSurfaceVariant,
            fontWeight = if (isSelected) FontWeight.Bold else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
        )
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

/** The front card in the middle. Its neighbours at the sides are smaller and turn away, like cards on a round stand. */
@Composable
private fun Carousel(pager: PagerState, width: Dp, cardWidth: Dp, keyOf: (Int) -> Any, card: @Composable (Int) -> Unit) {
    // Grows when the carousel appears, so that the cards slide out from behind the front one.
    val spread = remember { Animatable(0f) }
    LaunchedEffect(spread) { spread.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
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
            // Room for the shadow.
            Modifier.fillMaxWidth().padding(bottom = 34.dp).graphicsLayer {
                val distance = pager.getOffsetDistanceInPages(page)
                val away = abs(distance).coerceAtMost(1f)
                val side = direction * distance.coerceIn(-1f, 1f)
                cameraDistance = 3 * size.width / 72
                // It turns around the edge that is nearer to the front card.
                transformOrigin = TransformOrigin(0.5f - 0.5f * side, 0.5f)
                rotationY = NEIGHBOUR_TURN * side
                scaleX = 1 - (1 - NEIGHBOUR_SIZE) * away
                scaleY = scaleX
                translationX = -direction * (sign(distance) * away * -10.dp.toPx() + distance * size.width * (1 - spread.value))
            },
        ) {
            Box {
                // On the ground below, and stronger for the card in front.
                CardShadow(15.dp, top = 60.dp, bottom = 9.dp, inset = 20.dp) {
                    0.12f + 0.2f * (1 - abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f))
                }
                card(page)
            }
        }
    }
}
