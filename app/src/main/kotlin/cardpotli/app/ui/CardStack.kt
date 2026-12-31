package cardpotli.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import cardpotli.app.CardFace
import cardpotli.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A scroll position in pixels. [limit] is asked each time, because cards come and go and the cloth changes its height. */
@Stable
class Slide : ScrollableState {
    internal var limit: () -> Float = { 0f }
    private var value by mutableFloatStateOf(0f)
    val position get() = value.coerceIn(0f, limit())
    private val state = ScrollableState { by ->
        val from = position
        value = (from + by).coerceIn(0f, limit())
        value - from
    }

    fun jumpTo(position: Float) {
        value = position
    }

    override val isScrollInProgress get() = state.isScrollInProgress
    override val canScrollForward get() = position < limit()
    override val canScrollBackward get() = position > 0f
    override fun dispatchRawDelta(delta: Float) = state.dispatchRawDelta(delta)
    override suspend fun scroll(scrollPriority: MutatePriority, block: suspend ScrollScope.() -> Unit) = state.scroll(scrollPriority, block)
}

/** The places of the cards in pixels, before scrolling. */
private class Places(density: Density, val width: Float, val viewport: Float) {
    val card = width / CARD_SHAPE
    val gap = with(density) { 12.dp.toPx() }

    /** What stays in view of a card that is covered by the next one: its bank and nickname. */
    val strip = with(density) { 14.dp.toPx() + 41.sp.toPx() }
    val peek = with(density) { 10.dp.toPx() }

    fun top(index: Int) = if (index == 0) 0f else card + gap + (index - 1) * strip

    /** The end of the list. The lower part of the last card may stay behind the cloth. */
    fun end(count: Int) = if (count <= 1) card + gap else top(count - 1) + strip * 1.3f

    fun firstAt(scroll: Float) = floor((scroll - card - gap) / strip).toInt().coerceAtLeast(0)

    fun lastAt(scroll: Float) = ceil((scroll + viewport - card - gap) / strip).toInt() + 1
}

private const val CARDS_IN_DECK = 3

/**
 * All cards below each other, the first one in full and of the others the top with their names. A tap takes a card out:
 * it rises to the top and turns over, while the others sink into a small deck behind the cloth.
 *
 * @param below what belongs to the card that is out
 */
@Composable
internal fun CardStack(
    faces: List<CardFace>,
    out: OpenCard,
    padding: PaddingValues,
    slide: Slide,
    startAt: String? = null,
    below: @Composable () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val density = LocalDensity.current
    val isLow = isLowScreen()
    val room = this
    val cardWidth = if (isLow) min(maxWidth * 0.52f, (maxHeight - 20.dp) * CARD_SHAPE) else min(maxWidth - ScreenMargin * 2, 440.dp)
    val places = remember(cardWidth, maxHeight, density) {
        with(density) { Places(this, cardWidth.toPx(), room.maxHeight.toPx()) }
    }
    val count by rememberUpdatedState(faces.size)

    fun covered() = with(density) { padding.calculateBottomPadding().toPx() }
    slide.limit = { (places.end(count) - places.viewport + covered()).coerceAtLeast(0f) }
    remember(slide) {
        // The card to start with is somewhere in the middle, so that it can go back to where it belongs.
        val index = faces.indexOfFirst { it.card.id == startAt }
        if (index > 0) slide.jumpTo((places.top(index) - places.viewport * 0.3f).coerceAtLeast(0f))
        slide
    }

    // The card that is out has a scroll position of its own, for what stands below it.
    val outSlide = remember(out.id) { Slide() }
    var belowHeight by remember { mutableIntStateOf(0) }
    val belowTop = if (isLow) 0f else places.card + places.gap
    // Without room for the deck, it stays behind the cloth.
    val hasDeck = isLow || belowTop + belowHeight + places.peek * CARDS_IN_DECK <= places.viewport - covered()
    val deck by animateFloatAsState(if (hasDeck) places.peek * CARDS_IN_DECK else -places.peek, spring(stiffness = 400f), label = "deck")
    outSlide.limit = { (belowTop + belowHeight + deck.coerceAtLeast(0f) - places.viewport + covered()).coerceAtLeast(0f) }
    val moving = if (out.isOut) outSlide else slide
    val first by remember(places) { derivedStateOf { places.firstAt(slide.position) } }
    val last by remember(places) { derivedStateOf { places.lastAt(slide.position) } }
    val left = if (isLow && out.isOut) ScreenMargin else (maxWidth - cardWidth) / 2
    val overscroll = rememberOverscrollEffect()
    val scope = rememberCoroutineScope()

    Box(
        Modifier.fillMaxSize().overscroll(overscroll)
            .scrollable(moving, Orientation.Vertical, overscroll, reverseDirection = true)
            .semantics {
                verticalScrollAxisRange = ScrollAxisRange({ moving.position }, { moving.limit() })
                scrollBy { _, by ->
                    scope.launch { moving.animateScrollBy(by) }
                    true
                }
            },
    ) {
        for (index in first..minOf(last, faces.lastIndex)) {
            val face = faces[index]
            key(face.card.id) {
                StackedCard(
                    face,
                    out,
                    places,
                    index,
                    rank = index - first,
                    top = { slide.position },
                    outTop = { if (isLow) 0f else outSlide.position },
                    deckTop = { places.viewport - covered() - deck },
                    modifier = Modifier.width(cardWidth),
                    left = with(density) { left.toPx() },
                )
            }
        }
        val card = faces.firstOrNull { it.card.id == out.id }?.card
        if (card != null && !out.needsItsLock(card)) {
            val x = if (isLow) cardWidth + ScreenMargin * 2 else (room.maxWidth - cardWidth) / 2
            val width = if (isLow) room.maxWidth - x - ScreenMargin else cardWidth
            Box(
                // Below the other cards, so that it comes into view as they sink.
                Modifier.zIndex(-1f).offset {
                    val y = belowTop - outSlide.position
                    IntOffset(x.roundToPx(), y.roundToInt())
                }.width(width).onSizeChanged { belowHeight = it.height }.rise(),
            ) { below() }
        }
    }
}

@Composable
private fun StackedCard(
    face: CardFace,
    out: OpenCard,
    places: Places,
    index: Int,
    rank: Int,
    top: () -> Float,
    outTop: () -> Float,
    deckTop: () -> Float,
    left: Float,
    modifier: Modifier,
) {
    val card = face.card
    val isThis = out.id == card.id
    val wasThis = out.lastId == card.id
    // 0 in the list, 1 at the top or in the deck.
    val away = remember { Animatable(if (out.isOut) 1f else 0f) }
    LaunchedEffect(out.isOut) {
        val goal = if (out.isOut) 1f else 0f
        if (away.value == goal) return@LaunchedEffect
        awaitCalm()
        if (!wasThis) delay(minOf(rank, 5) * 12L)
        away.animateTo(goal, spring(dampingRatio = 0.88f, stiffness = 340f))
    }
    val place by animateFloatAsState(places.top(index), spring(dampingRatio = 0.85f, stiffness = 400f), label = "place")
    val x by animateFloatAsState(left, spring(dampingRatio = 0.85f, stiffness = 400f), label = "x")
    val touches = remember { MutableInteractionSource() }
    val label = stringResource(if (out.isOut) R.string.put_back else R.string.open_card)
    val hidden = out.isOut && !isThis
    Box(
        Modifier.zIndex(if (isThis) 1000f else index.toFloat()).offset {
            val goal = if (wasThis) -outTop() else deckTop() + minOf(rank, CARDS_IN_DECK) * places.peek
            // The card that rises must not swing past the top, where it would be cut off.
            val y = lerp(place - top(), goal, if (wasThis) away.value.coerceAtMost(1f) else away.value)
            IntOffset(x.roundToInt(), y.roundToInt())
        }.then(modifier).drawBehind {
            // A soft shadow on the card behind this one. The first two do not touch each other.
            val height = 12.dp.toPx()
            val inset = 8.dp.toPx()
            val side = 16.dp.toPx()
            // A card that turns leaves its shadow behind at once. Those deep in the deck lie on top of each other.
            val fading = if (wasThis) {
                12f
            } else if (rank > CARDS_IN_DECK) {
                1f
            } else {
                0.6f
            }
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.2f)), -height, inset),
                Offset(side, -height),
                Size(size.width - 2 * side, height + inset),
                alpha = if (index < 2) 0f else (1 - away.value * fading).coerceIn(0f, 1f),
            )
        }.clickable(touches, indication = null, onClickLabel = label) { if (out.isOut) out.putBack() else out.take(card) }
            .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        TurningCard(
            isTurned = isThis && !out.needsItsLock(card),
            touches,
            front = { CardFront(card, status = face.status) },
            back = { CardBack(face, if (isThis) out.secrets else null) { if (isThis) out.detailsFit = it } },
        )
    }
}

/** Lets what belongs to a card appear a moment after it, from a little below. */
@Composable
internal fun Modifier.rise(): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 260f)) }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1 - progress.value) * 36.dp.toPx()
    }
}
