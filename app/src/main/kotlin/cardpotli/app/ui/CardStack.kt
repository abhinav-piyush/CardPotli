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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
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
    val gap = with(density) { 18.dp.toPx() }

    /** What stays in view of a card that is covered by the next one: its bank and nickname, with some room. */
    val strip = with(density) { 34.dp.toPx() + 36.sp.toPx() }

    /** Above the cloth, cards sink away over this height. */
    val depth = strip * 1.55f

    fun top(index: Int) = if (index == 0) 0f else card + gap + (index - 1) * strip

    /** The end of the list, where the last card is in view as a whole. */
    fun end(count: Int) = top(count - 1) + card + gap

    fun firstAt(scroll: Float) = floor((scroll - card - gap) / strip).toInt().coerceAtLeast(0)

    fun lastAt(scroll: Float) = ceil((scroll + viewport - card - gap) / strip).toInt() + 1
}

/** From the edges of the screen to the cards. */
private val CARD_MARGIN = 26.dp

/** How far the cards in the stack lean back, and how much further where they sink away, in degrees. */
private const val LEAN = 9f
private const val SINK = 24f

/**
 * All cards below each other, the first one in full and of the others the top with their names. They lean back, and at
 * the bottom they come up out of a blur. A tap takes a card out: it rises to the top and turns over, while the others
 * sink out of sight.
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
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val isLow = isLowScreen()
    val room = this
    val cardWidth = if (isLow) min(maxWidth * 0.52f, (maxHeight - 20.dp) * CARD_SHAPE) else min(maxWidth - CARD_MARGIN * 2, 420.dp)
    val places = remember(cardWidth, maxHeight, density) {
        with(density) { Places(this, cardWidth.toPx(), room.maxHeight.toPx()) }
    }
    val count by rememberUpdatedState(faces.size)

    // Where the cloth, or what floats above it, begins.
    fun floor() = places.viewport - with(density) { padding.calculateBottomPadding().toPx() }
    slide.limit = { (places.end(count) - floor()).coerceAtLeast(0f) }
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
    outSlide.limit = { (belowTop + belowHeight - floor()).coerceAtLeast(0f) }
    val moving = if (out.isOut) outSlide else slide
    val first by remember(places) { derivedStateOf { places.firstAt(slide.position) } }
    val last by remember(places) { derivedStateOf { places.lastAt(slide.position) } }
    val left = if (isLow && out.isOut) ScreenMargin else (maxWidth - cardWidth) / 2
    val overscroll = rememberOverscrollEffect()
    val scope = rememberCoroutineScope()
    val depth by animateFloatAsState(if (out.isOut) places.depth * 0.25f else places.depth, label = "depth")

    Box(
        Modifier.fillMaxSize().dissolving(top = { moving.position }, floor = ::floor, depth = { depth }).overscroll(overscroll)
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
                    floor = ::floor,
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

/** Lets what scrolls fade away above the [floor], over the height [depth], and below the header once something is under it. */
private fun Modifier.dissolving(top: () -> Float, floor: () -> Float, depth: () -> Float) = offscreen().drawWithContent {
    drawContent()
    val end = floor() + 14.dp.toPx()
    val start = end - depth()
    val lower = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), start, end)
    drawRect(lower, Offset(0f, start), Size(size.width, size.height - start), blendMode = BlendMode.DstIn)
    val edge = 22.dp.toPx()
    val hidden = (top() / edge).coerceIn(0f, 1f)
    if (hidden > 0) {
        val upper = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1 - hidden), Color.Black), 0f, edge)
        drawRect(upper, size = Size(size.width, edge), blendMode = BlendMode.DstIn)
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
    floor: () -> Float,
    left: Float,
    modifier: Modifier,
) {
    val card = face.card
    val potli = LocalPotli.current
    val isThis = out.id == card.id
    val wasThis = out.lastId == card.id
    // 0 in the list, 1 at the top or out of sight.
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

    // 0 in the potli, 1 in its place. Right after unlocking, the cards fly out of it one after the other.
    fun flown() = potli.flown(rank)

    fun y(): Float {
        val goal = if (wasThis) -outTop() else places.viewport + rank * places.gap
        // The card that rises must not swing past the top, where it would be cut off.
        val y = lerp(place - top(), goal, if (wasThis) away.value.coerceAtMost(1f) else away.value)
        return lerp(places.viewport * 0.62f, y, flown())
    }
    Box(
        Modifier.zIndex(if (isThis) 1000f else index.toFloat()).offset { IntOffset(x.roundToInt(), y().roundToInt()) }
            .then(modifier).graphicsLayer {
                val flat = away.value.coerceIn(0f, 1f)
                val sunk = ((y() - floor() + places.depth) / places.depth).coerceIn(0f, 1f) * (1 - flat)
                transformOrigin = TransformOrigin(0.5f, 0f)
                cameraDistance = 3 * size.width / 72
                rotationX = -(if (index == 0) LEAN * 0.4f else LEAN) * (1 - flat) - SINK * sunk
                val flown = flown()
                scaleX = lerp(0.62f, 1 - 0.11f * sunk, flown)
                scaleY = scaleX
                rotationZ = (if (rank % 2 == 0) -9f else 9f) * (1 - flown)
                val blur = 7.dp.toPx() * sunk * sunk
                renderEffect = if (blur > 0.5f && flown == 1f) BlurEffect(blur, blur, TileMode.Decal) else null
            }.clickable(touches, indication = null, onClickLabel = label) { if (out.isOut) out.putBack() else out.take(card) }
            .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        // On the card behind this one. The first two do not touch each other, and a card that turns leaves its shadow behind.
        if (index >= 2) {
            CardShadow(9.dp, top = (-3).dp, bottom = 0.dp, inset = 7.dp, height = 24.dp) {
                0.42f * (1 - away.value * if (wasThis) 12f else 0.6f).coerceIn(0f, 1f)
            }
        }
        TurningCard(
            isTurned = isThis && !out.needsItsLock(card),
            touches,
            front = { CardFront(card, status = face.status) },
            back = { CardBack(face, if (isThis) out.secrets else null) { if (isThis) out.detailsFit = it } },
        )
    }
}

/** How far the card with this [rank] has come out of the opening potli, from 0 to 1. */
internal fun PotliState.flown(rank: Int): Float {
    val part = ((reveal * 1.5f - 0.2f - minOf(rank, 7) * 0.055f) / 0.7f).coerceIn(0f, 1f)
    return 1 - (1 - part) * (1 - part) * (1 - part)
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
