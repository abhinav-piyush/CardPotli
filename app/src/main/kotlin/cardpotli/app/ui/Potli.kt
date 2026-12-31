package cardpotli.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What the cord carries. */
sealed interface Beads {
    data object None : Beads

    /** One bead above the tab in use. */
    data class Tab(val index: Int, val count: Int) : Beads

    /** A bead that runs along the cord while [part] goes from 1 to 0. */
    class Time(val part: () -> Float) : Beads

    /** One bead for each typed digit, and empty ones up to [least]. */
    data class Digits(val least: Int, val typed: () -> Int) : Beads
}

/**
 * The cloth as it was last drawn. Every screen has its own cloth, and each new one starts with the shape of the one
 * before it. So it looks like a single cloth that opens, closes and moves.
 */
class PotliState {
    internal var height = 0f
    internal var rim = 0f
    internal var tie = 0f
    internal var beads = emptyList<Float>()

    /** A pull at the cord to one side, in pixels, after a wrong PIN. */
    private val tug = Animatable(0f)
    internal val pull get() = tug.value

    suspend fun refuse() {
        tug.snapTo(0f)
        tug.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 900f), initialVelocity = 1800f)
    }
}

val LocalPotli = staticCompositionLocalOf { PotliState() }

private class Move(val fromHeight: Float, val fromRim: Float, val fromTie: Float) {
    private val start = if (fromHeight == 0f) 1f else 0f // The first cloth of all is simply there.
    val height = Animatable(start)
    val tie = Animatable(start)
}

private class BeadMove(val from: List<Float>) {
    val progress = Animatable(if (from.isEmpty()) 1f else 0f)
}

/**
 * Waits until frames come quickly. Building a new page takes one or more long frames, and a movement that starts before
 * they are over would jump over its first part.
 */
internal suspend fun awaitCalm() {
    var last = withFrameNanos { it }
    repeat(MOST_FRAMES) {
        val now = withFrameNanos { it }
        if (now - last < CALM_NANOS) return
        last = now
    }
}

private const val MOST_FRAMES = 6
private const val CALM_NANOS = 40_000_000L

/** How far the cloth reaches over the page, for the padding of what scrolls behind it. */
private class ClothPadding : PaddingValues {
    var top by mutableStateOf(0.dp)
    var bottom by mutableStateOf(0.dp)
    var left by mutableStateOf(0.dp)
    var right by mutableStateOf(0.dp)

    override fun calculateTopPadding() = top
    override fun calculateBottomPadding() = bottom
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = left
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = right
}

/** From the edge of the cloth to what stands on it. */
private val RIM = 28.dp

/** The tied potli needs this much height for its neck, and looks best with a lot more. */
private val SMALLEST_POTLI = 104.dp
private val LARGEST_POTLI = 370.dp

private enum class Part { CLOTH, DRAWING, PAGE }

/**
 * A page with the cloth at its bottom, or at its right side when the screen is low. The [cloth] holds what the thumb
 * needs. Whatever is on the page can scroll behind it: the page gets the padding that keeps it in view.
 *
 * @param job names what the cloth is for. When it changes, the cloth moves to its new size. While it stays the same, the
 * cloth follows its content at once, for example the keyboard.
 * @param isTied whether the potli is closed, with its neck and cord in view
 * @param sideWidth of the cloth on a low screen
 */
@Composable
fun ClothPage(
    job: Any,
    cloth: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    isTied: Boolean = false,
    beads: Beads = Beads.None,
    sideWidth: Dp = 340.dp,
    page: @Composable (PaddingValues) -> Unit,
) {
    val potli = LocalPotli.current
    val isLow = isLowScreen()
    val move = remember(job, isLow) { Move(if (isLow) 0f else potli.height, potli.rim, potli.tie) }
    LaunchedEffect(move) {
        awaitCalm()
        launch { move.height.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 260f)) }
        move.tie.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 420f))
    }
    val beadKey: Any? = when (beads) {
        Beads.None -> null
        is Beads.Tab -> beads
        is Beads.Time -> Beads.Time::class
        is Beads.Digits -> Beads.Digits::class
    }
    val beadMove = remember(beadKey, isLow) { BeadMove(if (isLow) emptyList() else potli.beads) }
    LaunchedEffect(beadMove) {
        awaitCalm()
        beadMove.progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 500f))
    }
    val pop = remember { Animatable(0f) }
    val digits = (beads as? Beads.Digits)?.typed
    if (digits != null) {
        LaunchedEffect(Unit) {
            snapshotFlow(digits).drop(1).collect {
                if (it > 0) {
                    pop.snapTo(1f)
                    launch { pop.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 900f)) }
                }
            }
        }
    }
    val padding = remember { ClothPadding() }
    val size = remember { ClothSize() }
    val colours = LocalCloth.current
    val bars = WindowInsets.safeDrawing
    val drawing: @Composable () -> Unit = {
        Canvas(Modifier.fillMaxSize()) {
            val drawn = lerp(move.fromHeight, size.goal, move.height.value).coerceAtLeast(0f)
            val tie = lerp(move.fromTie, if (isTied && !isLow) 1f else 0f, move.tie.value).coerceAtLeast(0f)
            val rim = lerp(move.fromRim, size.rim, move.tie.value).coerceAtLeast(0f)
            // A cloth at the side is the same drawing with both directions swapped.
            val area = if (isLow) Size(this.size.height, this.size.width) else this.size
            withTransform({ if (isLow) transform(swap) }) {
                val cord = Cord(area, drawn, rim, tie, potli.pull, density)
                drawPotli(colours, area, cord, rim, tie)
                // At the side, the tabs stand closer together than the cord is long.
                val goals = if (isLow && beads is Beads.Tab) emptyList() else beads.places(area.width, this)
                val places = drawBeads(colours, cord, beadMove.from, goals, beadMove.progress.value, beads, pop.value)
                if (!isLow) {
                    potli.height = drawn
                    potli.rim = rim
                    potli.tie = tie
                    potli.beads = places
                }
            }
        }
    }

    SubcomposeLayout(modifier.fillMaxSize()) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val rim = RIM.roundToPx()
        val left = bars.getLeft(this, layoutDirection)
        val right = bars.getRight(this, layoutDirection)
        val room = if (isLow) {
            Constraints.fixedWidth((sideWidth.roundToPx() + right).coerceAtMost(width * 3 / 5)).copy(maxHeight = height)
        } else {
            Constraints.fixedWidth(width).copy(maxHeight = height - rim)
        }
        val sides = if (isLow) {
            WindowInsetsSides.Right + WindowInsetsSides.Vertical
        } else {
            WindowInsetsSides.Horizontal +
                WindowInsetsSides.Bottom
        }
        val held = subcompose(Part.CLOTH) {
            OnCloth {
                Column(
                    // Without a pointer input, touches between the buttons would reach the cards behind the cloth.
                    Modifier.pointerInput(Unit) {}.graphicsLayer {
                        val progress = move.height.value
                        val behind = (size.goal - move.fromHeight) * (1 - progress)
                        // While the potli opens, its neck is still where the content will be.
                        val from = move.fromTie * 0.5f
                        alpha = ((progress - from) * 1.8f / (1 - from)).coerceIn(0f, 1f)
                        translationY = behind
                    }.windowInsetsPadding(bars.only(sides)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { Column(Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()), content = cloth) }
            }
        }.single().measure(room)

        padding.top = bars.getTop(this).toDp()
        padding.left = left.toDp()
        padding.right = (if (isLow) held.width + rim * 0.7f else right.toFloat()).toDp()
        // While the potli is tied, its size depends on the page.
        padding.bottom = if (isLow) {
            bars.getBottom(this).toDp()
        } else if (isTied) {
            0.dp
        } else {
            (held.height + rim).toDp()
        }
        val pageParts = subcompose(Part.PAGE) { page(padding) }
        val aroundNeck = if (isTied && !isLow) {
            // The text above the potli comes first, and the potli gets the rest.
            val text = pageParts.maxOf { it.maxIntrinsicHeight(width) }
            (height - held.height - text).toFloat().coerceIn(SMALLEST_POTLI.toPx(), LARGEST_POTLI.toPx())
        } else {
            rim.toFloat()
        }
        val goal = if (isLow) held.width + rim * 0.7f else held.height + aroundNeck
        size.rim = aroundNeck
        size.goal = goal
        if (!isLow) padding.bottom = goal.toDp()

        val whole = Constraints.fixed(width, height)
        val pages = pageParts.map { it.measure(whole) }
        val drawn = subcompose(Part.DRAWING, drawing).single().measure(whole)
        layout(width, height) {
            pages.forEach { it.place(0, 0) }
            drawn.place(0, 0)
            if (isLow) held.place(width - held.width, (height - held.height) / 2) else held.place(0, height - held.height)
        }
    }
}

/** Written while measuring, read while drawing. [rim] is the height between the top of the cloth and its content. */
private class ClothSize {
    var goal by mutableFloatStateOf(0f)
    var rim by mutableFloatStateOf(0f)
}

private val swap = Matrix().apply {
    values[Matrix.ScaleX] = 0f
    values[Matrix.ScaleY] = 0f
    values[Matrix.SkewX] = 1f
    values[Matrix.SkewY] = 1f
}

/** The middle of each bead, from the left edge. */
private fun Beads.places(width: Float, density: DrawScope): List<Float> = with(density) {
    when (this@places) {
        Beads.None -> emptyList()

        is Beads.Tab -> listOf(width * (index + 0.5f) / count)

        is Beads.Time -> listOf(lerp(20.dp.toPx(), width - 20.dp.toPx(), part()))

        is Beads.Digits -> {
            val count = maxOf(least, typed())
            val gap = minOf(20.dp, 118.dp / count).toPx()
            List(count) { width / 2 + (it - (count - 1) / 2f) * gap }
        }
    }
}

/** The line of the cord. It runs across the whole cloth, or around the neck of the tied potli. */
private class Cord(area: Size, height: Float, rim: Float, tie: Float, val pull: Float, dp: Float) {
    val middle = area.width / 2 + pull * tie
    val top = area.height - height
    val neck = lerp(area.width / 2 + 4 * dp, 62 * dp, tie)
    val sag = lerp(14 * dp, 18 * dp, tie)
    val y = top + lerp(12 * dp, rim * 0.35f, tie)

    /** The size of the tied potli compared with the drawing it comes from. */
    val scale = rim * 0.35f / (122 * dp)

    fun height(x: Float): Float {
        val part = ((x - (middle - neck)) / (2 * neck)).coerceIn(0f, 1f)
        return y + 2 * part * (1 - part) * sag
    }
}

/** The dips and tips along the gathered opening: where they are between -1 and 1, and how high above the cord. */
private val dips = listOf(-1f to 90f, -0.72f to 94f, -0.4f to 100f, 0f to 104f, 0.4f to 100f, 0.72f to 94f, 1f to 90f)
private val tips = listOf(-0.87f to 109f, -0.6f to 117f, -0.22f to 124f, 0.22f to 124f, 0.6f to 117f, 0.87f to 109f)

private fun DrawScope.drawPotli(colours: ClothColours, area: Size, cord: Cord, rim: Float, tie: Float) {
    val dp = density
    val left = cord.middle - cord.neck
    val right = cord.middle + cord.neck
    val scale = cord.scale

    // The gathered opening above the cord. Without the tie it is the plain rim, which hangs a little lower in the middle.
    val half = lerp(cord.neck, 106 * dp * scale.coerceIn(0.85f, 1.1f), tie)
    fun x(place: Float) = cord.middle + place * half
    fun y(place: Float, above: Float) = lerp(cord.top + (1 - place * place) * 7 * dp, cord.y - above * scale * dp, tie)
    val side = lerp(1f, 0.8f, tie)
    val opening = Path().apply {
        moveTo(left, cord.y)
        cubicTo(left, cord.y - 14 * dp * scale, x(-side), y(-1f, 50f), x(-1f), y(-1f, 90f))
        for (index in tips.indices) {
            val (tip, tipHeight) = tips[index]
            val (dip, dipHeight) = dips[index + 1]
            quadraticTo(x(tip), y(tip, tipHeight), x(dip), y(dip, dipHeight))
        }
        cubicTo(x(side), y(1f, 50f), right, cord.y - 14 * dp * scale, right, cord.y)
        quadraticTo(cord.middle, cord.y + cord.sag, left, cord.y)
        close()
    }
    drawPath(opening, lerp(colours.cloth, colours.dark, tie.coerceIn(0f, 1f)))
    val visible = ((tie - 0.5f) * 2).coerceIn(0f, 1f)
    if (visible > 0) {
        for ((bottom, top) in listOf(-0.68f to -0.72f, -0.34f to -0.38f, 0f to 0f, 0.34f to 0.38f, 0.68f to 0.72f)) {
            val fold = Path().apply {
                moveTo(cord.middle + bottom * cord.neck, cord.y)
                quadraticTo(
                    cord.middle + bottom * cord.neck * 1.1f,
                    cord.y - 40 * dp * scale,
                    x(top),
                    cord.y - 82 * scale * dp,
                )
            }
            drawPath(fold, colours.cloth, visible, Stroke(2.4f * dp, cap = StrokeCap.Round))
        }
    }

    // The body. Below the neck it widens until it fills the screen.
    val shoulder = rim * 0.65f * tie
    val body = Path().apply {
        val spread = 30 * dp * tie
        moveTo(left, cord.y)
        cubicTo(left - 10 * dp * tie, cord.y + shoulder * 0.38f, -4 * dp, cord.y + shoulder * 0.32f, -spread, cord.y + shoulder)
        lineTo(-spread, area.height)
        lineTo(area.width + spread, area.height)
        lineTo(area.width + spread, cord.y + shoulder)
        cubicTo(
            area.width + 4 * dp,
            cord.y + shoulder * 0.32f,
            right + 10 * dp * tie,
            cord.y + shoulder * 0.38f,
            right,
            cord.y,
        )
        quadraticTo(cord.middle, cord.y + cord.sag, left, cord.y)
        close()
    }
    drawPath(body, colours.cloth)
    if (visible > 0) {
        val length = shoulder / (224 * dp)
        for ((from, to, down) in folds) {
            val fold = Path().apply {
                val start = cord.y + 12 * dp
                moveTo(cord.middle + from * dp, start)
                cubicTo(
                    cord.middle + from * 1.05f * dp,
                    start + 38 * dp * length,
                    cord.middle + to * 0.6f * dp,
                    start + 68 * dp * length,
                    cord.middle + to * 0.8f * dp,
                    start + down * dp * length,
                )
            }
            drawPath(fold, colours.dark, visible, Stroke(2.2f * dp, cap = StrokeCap.Round))
        }
        for ((dx, dy) in listOf(22f to 52f, 5f to 43f)) {
            val end = Offset(right + dx * dp, cord.y + dy * dp)
            val string = Path().apply {
                moveTo(right, cord.y)
                cubicTo(right + dx * dp, cord.y + 2 * dp, end.x + 6 * dp, cord.y + 24 * dp, end.x, end.y)
            }
            drawPath(string, colours.cord, visible, Stroke(3 * dp, cap = StrokeCap.Round))
            drawCircle(colours.cord, 5.5f * dp, end, visible)
        }
    }
    val line = Path().apply {
        moveTo(left - 3 * dp, cord.y)
        quadraticTo(cord.middle, cord.y + cord.sag, right + 3 * dp, cord.y)
    }
    drawPath(line, colours.cord, style = Stroke(lerp(2.2f, 3.6f, tie) * dp, cap = StrokeCap.Round))
}

private val folds = listOf(
    Triple(-46f, -150f, 104f),
    Triple(-30f, -96f, 136f),
    Triple(-14f, -40f, 120f),
    Triple(14f, 34f, 142f),
    Triple(30f, 100f, 112f),
    Triple(46f, 152f, 138f),
)

/** Draws the beads on their way from the places they had, and returns where they are now. */
private fun DrawScope.drawBeads(
    colours: ClothColours,
    cord: Cord,
    from: List<Float>,
    to: List<Float>,
    progress: Float,
    beads: Beads,
    pop: Float,
): List<Float> {
    val typed = (beads as? Beads.Digits)?.typed()
    val places = mutableListOf<Float>()
    for (index in 0 until maxOf(from.size, to.size)) {
        // A bead that is too many slides to the last one that stays, and a new one comes out of the last one there was.
        val start = from.getOrNull(index) ?: from.lastOrNull() ?: to[index]
        val goal = to.getOrNull(index) ?: to.lastOrNull() ?: start
        val x = lerp(start, goal, progress) + if (typed != null) cord.pull else 0f
        val y = cord.height(x)
        val shown = if (to.isEmpty()) 1 - progress.coerceIn(0f, 1f) else 1f
        val middle = Offset(x, y)
        if (index < to.size || progress < 0.98f) {
            if (typed == null || index < typed) {
                val growth = if (typed != null && index == typed - 1) 1 + 0.45f * pop else 1f
                drawCircle(colours.cord, (if (typed == null) 6.dp else 7.5.dp).toPx() * growth * shown, middle)
            } else {
                drawCircle(colours.cloth, 6.5.dp.toPx() * shown, middle)
                drawCircle(colours.cord, 6.5.dp.toPx() * shown, middle, style = Stroke(2.2.dp.toPx()))
            }
        }
        if (index < to.size) places += lerp(start, goal, progress)
    }
    return places
}
