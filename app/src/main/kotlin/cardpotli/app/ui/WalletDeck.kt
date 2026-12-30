package cardpotli.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cardpotli.app.R
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** How far the first card behind the front one peeks out. The second shows a little less. */
private val PEEK = 16.dp
private val STACK_PEEK = 30.dp

/** Room for the shadow below a card. */
private val SHADOW_ROOM = 44.dp

private const val CARDS_BEHIND = 2
private const val NEIGHBOUR_SIZE = 0.88f

/** The cards as a stack or a carousel, as large as [width] and [maxHeight] allow. */
@Composable
internal fun Deck(pager: PagerState, isCarousel: Boolean, width: Dp, maxHeight: Dp, keyOf: (Int) -> Any, card: @Composable (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }
    val counterHeight = with(LocalDensity.current) { 32.sp.toDp() }
    val room = maxHeight - counterHeight
    Box(Modifier.width(width)) {
        if (isCarousel) {
            Column(Modifier.padding(top = counterHeight)) {
                Carousel(pager, width, min(width * 0.8f, (room - 76.dp) * CARD_SHAPE), keyOf, card)
                if (pager.pageCount > 1) CarouselControls(pager, Modifier.fillMaxWidth().height(56.dp))
            }
        } else {
            Stack(pager, counterHeight, min(width - ScreenMargin * 2, (room - STACK_PEEK - SHADOW_ROOM) * CARD_SHAPE), keyOf, card)
        }
        if (pager.pageCount > 1) {
            Text(
                stringResource(R.string.position, pager.currentPage + 1, pager.pageCount),
                Modifier.align(Alignment.TopEnd).padding(horizontal = ScreenMargin + 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Lets a swipe anywhere on this move the deck as well. */
@Composable
internal fun Modifier.swipes(pager: PagerState, isCarousel: Boolean, enabled: Boolean): Modifier {
    val orientation = if (isCarousel) Orientation.Horizontal else Orientation.Vertical
    val reverse = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, orientation, reverseScrolling = false)
    return scrollable(pager, orientation, enabled, reverse, fling(pager))
}

/** Settles on a card. A fast swipe may pass several. */
@Composable
private fun fling(pager: PagerState) = PagerDefaults.flingBehavior(pager, PagerSnapDistance.atMost(6), snapPositionalThreshold = 0.35f)

/** Counts from where the deck is heading, so that quick taps add up. */
private suspend fun PagerState.step(by: Int) = animateScrollToPage((targetPage + by).coerceIn(0, pageCount - 1))

/** The next and previous card for screen readers and switches, which cannot swipe. */
@Composable
internal fun Modifier.stepActions(pager: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val next = stringResource(R.string.next_card)
    val previous = stringResource(R.string.previous_card)
    fun step(label: String, by: Int) = CustomAccessibilityAction(label) {
        scope.launch { pager.step(by) }
        true
    }
    return semantics {
        customActions = buildList {
            if (pager.currentPage < pager.pageCount - 1) add(step(next, 1))
            if (pager.currentPage > 0) add(step(previous, -1))
        }
    }
}

/**
 * One card in front and the next two behind it. The front card follows the finger up, while the
 * others move forward. It disappears under [cover], the strip above the stack.
 */
@Composable
private fun Stack(pager: PagerState, cover: Dp, cardWidth: Dp, keyOf: (Int) -> Any, card: @Composable (Int) -> Unit) {
    val cardHeight = cardWidth / CARD_SHAPE
    // Less than the height of a card, so that a long stack takes fewer swipes.
    val step = cardHeight * 0.75f
    val spread = rememberSpread()
    val background = MaterialTheme.colorScheme.background
    VerticalPager(
        pager,
        Modifier.fillMaxWidth().height(cover + STACK_PEEK + cardHeight + SHADOW_ROOM).drawWithContent {
            drawContent()
            val end = cover.toPx()
            drawRect(
                Brush.verticalGradient(0.4f to background, 1f to background.copy(alpha = 0f), endY = end),
                size = Size(size.width, end),
            )
        },
        contentPadding = PaddingValues(top = cover + STACK_PEEK, bottom = cardHeight + SHADOW_ROOM - step),
        beyondViewportPageCount = CARDS_BEHIND + 1,
        horizontalAlignment = Alignment.CenterHorizontally,
        flingBehavior = fling(pager),
        key = keyOf,
    ) { page ->
        Box(
            Modifier.zIndex(-page.toFloat()).wrapContentHeight(Alignment.Top, unbounded = true)
                .graphicsLayer {
                    val distance = pager.getOffsetDistanceInPages(page)
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    if (distance <= 0) {
                        // A step alone would leave the lower part of the card in view, so it speeds up on its way out.
                        translationY = -distance * distance * (size.height + STACK_PEEK.toPx() - step.toPx())
                    } else {
                        val behind = distance.coerceAtMost(CARDS_BEHIND.toFloat())
                        translationY = -distance * step.toPx() - behind * (PEEK - 1.dp * behind).toPx() * spread()
                        scaleX = 1 - 0.06f * behind
                        scaleY = scaleX
                        alpha = (CARDS_BEHIND + 1 - distance).coerceIn(0f, 1f)
                    }
                }
                .padding(start = ScreenMargin, end = ScreenMargin, bottom = SHADOW_ROOM).width(cardWidth)
                .dimmed(background) { 0.18f * pager.getOffsetDistanceInPages(page).coerceIn(0f, CARDS_BEHIND.toFloat()) },
        ) { card(page) }
    }
}

/** The front card in the middle, with its neighbours at the sides, smaller and dimmed. */
@Composable
private fun Carousel(pager: PagerState, width: Dp, cardWidth: Dp, keyOf: (Int) -> Any, card: @Composable (Int) -> Unit) {
    val spread = rememberSpread()
    val background = MaterialTheme.colorScheme.background
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    HorizontalPager(
        pager,
        Modifier.width(width),
        contentPadding = PaddingValues(horizontal = (width - cardWidth) / 2),
        beyondViewportPageCount = 1,
        flingBehavior = fling(pager),
        key = keyOf,
    ) { page ->
        Box(
            Modifier.padding(bottom = 20.dp).graphicsLayer {
                val distance = pager.getOffsetDistanceInPages(page)
                val away = abs(distance).coerceAtMost(1f)
                scaleX = 1 - (1 - NEIGHBOUR_SIZE) * away
                scaleY = scaleX
                // Closes most of the gap that the smaller size leaves.
                val gap = size.width * (1 - NEIGHBOUR_SIZE) / 2 - 12.dp.toPx()
                translationX = -direction * (sign(distance) * away * gap + distance * size.width * (1 - spread()))
            }.dimmed(background) { 0.4f * abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f) },
        ) { card(page) }
    }
}

/** Grows from 0 to 1 when a deck appears, so that its cards slide out from behind the front one. */
@Composable
private fun rememberSpread(): () -> Float {
    val spread = remember { Animatable(0f) }
    LaunchedEffect(spread) { spread.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    return spread::value
}

/** Covers a card with the [background] colour. Transparency would show the cards behind it. */
@Composable
private fun Modifier.dimmed(background: Color, amount: () -> Float): Modifier {
    val radius = 20.dp
    return drawWithContent {
        drawContent()
        drawRoundRect(background, cornerRadius = CornerRadius(radius.toPx()), alpha = amount())
    }
}

private const val DOTS = 7

/** Previous and next, with dots between them. In a long list only [DOTS] of them are visible and move along. */
@Composable
private fun CarouselControls(pager: PagerState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    Row(modifier, Arrangement.Center, Alignment.CenterVertically) {
        IconButton({ scope.launch { pager.step(-1) } }, enabled = pager.currentPage > 0) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.previous_card), Modifier.rotate(180f))
        }
        Dots(pager)
        IconButton({ scope.launch { pager.step(1) } }, enabled = pager.currentPage < pager.pageCount - 1) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.next_card))
        }
    }
}

@Composable
private fun Dots(pager: PagerState) {
    val active = MaterialTheme.colorScheme.primary
    val other = MaterialTheme.colorScheme.outline
    val shown = pager.pageCount.coerceAtMost(DOTS)
    Canvas(Modifier.size(width = 12.dp * shown + 12.dp, height = 6.dp)) {
        val position = pager.currentPage + pager.currentPageOffsetFraction
        val first = (position - DOTS / 2).coerceIn(0f, (pager.pageCount - shown).toFloat())
        val step = 12.dp.toPx()
        var x = -(first - floor(first)) * step + step / 4
        for (page in floor(first).toInt()..(first + shown).toInt().coerceAtMost(pager.pageCount - 1)) {
            // 1 for the current card. Dots shrink towards an end that has more cards behind it.
            val nearness = (1 - abs(page - position)).coerceAtLeast(0f)
            val fromStart = edgeScale(page - first, hidden = first)
            val fromEnd = edgeScale(first + shown - 1 - page, hidden = pager.pageCount - shown - first)
            val height = size.height * minOf(fromStart, fromEnd)
            val width = height + step * nearness
            drawRoundRect(
                lerp(other, active, nearness),
                Offset(x + (size.height - height) / 2, (size.height - height) / 2),
                Size(width, height),
                CornerRadius(height / 2),
                alpha = 0.5f + 0.5f * nearness,
            )
            x += step + step * nearness
        }
    }
}

/** The size of a dot that is [distance] dots away from an end of the row with [hidden] more beyond it. */
private fun edgeScale(distance: Float, hidden: Float) = 1 - hidden.coerceIn(0f, 1f) * (0.4f - distance).coerceIn(0f, 1f)
