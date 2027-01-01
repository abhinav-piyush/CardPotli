package cardpotli.app.ui

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.activity.BackEventCompat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The shape of the cloth. */
enum class Cloth {
    /** A potli that is tied shut, with its neck in view. */
    TIED,

    /** A small bar that floats above the lower edge. */
    BAR,

    /** Fills the width down to the lower edge. It is for keys. */
    SHEET,

    /** No cloth. What would be on it stands on the page. */
    NONE,
}

/** What the cord carries. */
sealed interface Beads {
    data object None : Beads

    /** A mark above the tab in use. */
    data class Tab(val index: Int, val count: Int) : Beads

    /** A bead that runs along a line while [part] goes from 1 to 0. */
    class Time(val part: () -> Float) : Beads

    /** One bead for each typed digit, and empty ones up to [least]. */
    data class Digits(val least: Int, val typed: () -> Int) : Beads
}

/**
 * The measures of the cloth in pixels.
 *
 * @param body from the lower edge of the screen to the top of the cloth, without the [neck]
 * @param side from the edges of the screen to the cloth
 * @param below from the lower edge of the screen to the cloth. Below zero, its lower corners are out of sight
 * @param notch the room for the + in its top edge, from 0 to 1
 */
private data class Form(
    val body: Float = 0f,
    val neck: Float = 0f,
    val side: Float = 0f,
    val below: Float = 0f,
    val round: Float = 0f,
    val notch: Float = 0f,
)

private fun lerp(from: Form, to: Form, part: Float, neckPart: Float) = Form(
    lerp(from.body, to.body, part),
    lerp(from.neck, to.neck, neckPart).coerceAtLeast(0f),
    lerp(from.side, to.side, part).coerceAtLeast(0f),
    lerp(from.below, to.below, part),
    lerp(from.round, to.round, part).coerceAtLeast(0f),
    // The + gets its place only when the cloth has nearly arrived.
    lerp(from.notch, to.notch, ((part - 0.4f) / 0.6f).coerceAtLeast(0f)),
)

/**
 * The cloth as it was last drawn. Every screen has its own cloth, and each new one starts with the shape of the one
 * before it. So it looks like a single cloth that opens, closes and moves.
 */
class PotliState(private val scope: CoroutineScope) {
    private var form: Form? = null
    private var tie = 0f
    private var beads = emptyList<Float>()

    /** A pull at the cord to one side, in pixels, and how much tighter than usual it is, from 0 to 1. */
    private val tug = Animatable(0f)
    private val tightness = Animatable(0f)

    /** Runs from 0 to 1 once while the potli opens. */
    private var opening: Animatable<Float, AnimationVector1D>? = null

    /** How far the wallet has come out of the potli, from 0 to 1. */
    val reveal get() = opening?.value ?: 1f

    /** A back gesture that is not finished yet: how far it is, from 0 to 1, and 1 or -1 for the side it comes from. */
    internal var swipe by mutableFloatStateOf(0f)
    internal var swipeSide by mutableFloatStateOf(1f)

    /** Lets the page go after a back gesture. What comes next grows from the size that the last page had. */
    internal fun endSwipe() {
        scope.launch { animate(swipe, 0f, animationSpec = spring(stiffness = 500f)) { value, _ -> swipe = value } }
    }

    /** After a wrong PIN, the potli pulls its cord tight and shakes its head. */
    suspend fun refuse() = coroutineScope {
        launch {
            tug.snapTo(0f)
            tug.animateTo(0f, spring(dampingRatio = 0.16f, stiffness = 1000f), initialVelocity = 2000f)
        }
        tightness.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
        tightness.animateTo(1f, tween(240))
        tightness.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 260f))
    }

    /** Only a potli that was tied can open. */
    private fun prepareToOpen() = (if (tie > 0.5f) Animatable(0f) else null).also { opening = it }

    private suspend fun open(opening: Animatable<Float, AnimationVector1D>) {
        awaitCalm()
        opening.animateTo(1f, tween(900, delayMillis = 160, easing = LinearEasing))
    }

    /** A movement of the cloth from the shape it has now, and of its beads. */
    private class Move(val from: Form?, val fromTie: Float) {
        val shape = Animatable(if (from == null) 1f else 0f) // The first cloth of all is simply there.
        val knot = Animatable(if (from == null) 1f else 0f)

        suspend fun run(isTied: Boolean) = coroutineScope {
            awaitCalm()
            if (fromTie > 0.5f && !isTied) {
                // First the cord comes loose and the mouth opens, then the cloth sinks away from the cards.
                launch { knot.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
                shape.animateTo(1f, tween(700, delayMillis = 260, easing = settle))
            } else {
                launch { knot.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 300f)) }
                shape.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 320f))
            }
        }
    }

    private class BeadMove(val from: List<Float>) {
        val progress = Animatable(if (from.isEmpty()) 1f else 0f)
    }

    /**
     * A page with the cloth at its bottom, or at its right side when the screen is low. The [cloth] holds what the thumb
     * needs. Whatever is on the page can scroll behind it: the page gets the padding that keeps it in view.
     *
     * @param job names what the cloth is for. When it changes, the cloth moves to its new size. While it stays the same,
     * the cloth follows its content at once, for example the keyboard.
     * @param above floats over the page, above the cloth or the keyboard
     * @param hasNotch whether the content starts with the upper half of a + in the middle, see [NOTCH_LIFT]
     * @param barWidth of a bar, if the screen is wide enough
     * @param sideWidth of the cloth on a low screen
     */
    @Composable
    internal fun Page(
        job: Any,
        shape: Cloth,
        cloth: @Composable ColumnScope.() -> Unit,
        above: (@Composable () -> Unit)?,
        hasNotch: Boolean,
        beads: Beads,
        barWidth: Dp,
        sideWidth: Dp,
        page: @Composable (PaddingValues) -> Unit,
    ) {
        val isLow = isLowScreen()
        val isTied = shape == Cloth.TIED && !isLow
        val opening = remember { prepareToOpen() }
        if (opening != null) LaunchedEffect(opening) { open(opening) }
        val move = remember(job, isLow) { Move(form.takeIf { !isLow }, tie) }
        LaunchedEffect(move) { move.run(isTied) }
        val beadKey: Any? = when (beads) {
            Beads.None -> null
            is Beads.Tab -> beads
            is Beads.Time -> Beads.Time::class
            is Beads.Digits -> Beads.Digits::class
        }
        val beadMove = remember(beadKey, isLow) { BeadMove(if (isLow) emptyList() else this.beads) }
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
        val goal = remember { ClothGoal() }
        val colours = LocalCloth.current
        val track = if (shape == Cloth.NONE) MaterialTheme.colorScheme.outlineVariant else Color.White.copy(alpha = 0.26f)
        NavigationButtons(isOnCloth = !isLow && (shape == Cloth.TIED || shape == Cloth.SHEET))
        val drawing: @Composable () -> Unit = {
            val shadow = remember(colours) { Shadow(colours.dark) }
            Canvas(Modifier.fillMaxSize()) {
                val knot = lerp(move.fromTie, if (isTied) 1f else 0f, move.knot.value).coerceAtLeast(0f)
                val drawn = lerp(move.from ?: goal.form, goal.form, move.shape.value, move.knot.value)
                // A cloth at the side is the same drawing with both directions swapped.
                val area = if (isLow) Size(size.height, size.width) else size
                val cord = Cord(area, drawn, knot, tug.value, tightness.value, density)
                val line = BeadLine(area, drawn, cord, knot, beads, goal.line, track)
                withTransform({ if (isLow) transform(swap) }) {
                    if (knot > 0.004f) {
                        drawPotli(colours, area, drawn, cord, knot, tightness.value)
                    } else {
                        drawCloth(colours, area, drawn, shadow)
                    }
                    if (isLow && beads is Beads.Digits) drawBeads(colours, line, emptyList(), beadMove.progress.value, pop.value)
                }
                // Time runs from side to side wherever the cloth is. At the side there is no room for the mark above a tab.
                if (isLow && beads is Beads.Time) drawBeads(colours, line, emptyList(), beadMove.progress.value, 0f)
                if (!isLow) {
                    this@PotliState.beads = drawBeads(colours, line, beadMove.from, beadMove.progress.value, pop.value)
                    form = drawn
                    tie = knot
                }
            }
        }
        val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val keyboard = WindowInsets.ime
        val sides = if (isLow) {
            WindowInsetsSides.Right + WindowInsetsSides.Vertical
        } else {
            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
        }
        val isBar = shape == Cloth.BAR

        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val bottom = bars.getBottom(this)
            val right = bars.getRight(this, layoutDirection)
            val typing = keyboard.getBottom(this)
            val gap = when {
                !isBar -> 0
                isLow -> right + 10.dp.roundToPx()
                else -> maxOf(bottom + 2.dp.roundToPx(), 14.dp.roundToPx())
            }
            val barSide = maxOf(16.dp.roundToPx(), (width - barWidth.roundToPx()) / 2)
            val rim = (if (beads is Beads.Digits) 34.dp else 16.dp).roundToPx()
            val room = when {
                isLow -> Constraints.fixedWidth((sideWidth.roundToPx() + if (isBar) 0 else right).coerceAtMost(width * 3 / 5))
                isBar -> Constraints.fixedWidth(width - 2 * barSide)
                else -> Constraints.fixedWidth(width)
            }
            val held = subcompose(Part.CLOTH) {
                val content = @Composable {
                    Column(
                        // Without a pointer input, touches between the buttons would reach the cards behind the cloth.
                        (if (shape == Cloth.NONE) Modifier else Modifier.pointerInput(Unit) {})
                            .graphicsLayer { alpha = ((move.shape.value - 0.35f) / 0.5f).coerceIn(0f, 1f) }
                            .then(if (isBar) Modifier else Modifier.windowInsetsPadding(bars.union(keyboard).only(sides))),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { Column(Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()), content = cloth) }
                }
                if (shape == Cloth.NONE) content() else OnCloth(content)
            }.single().measure(room.copy(maxHeight = if (isLow) height else height - rim))

            val atSide = if (isLow) held.width + gap else 0
            padding.top = bars.getTop(this).toDp()
            padding.left = bars.getLeft(this, layoutDirection).toDp()
            padding.right = (if (isLow) atSide + 16.dp.roundToPx() else right).toDp()
            val pageParts = subcompose(Part.PAGE) { Box(Modifier.followsBack(this@PotliState)) { page(padding) } }

            val round = 32.dp.toPx()
            goal.form = when (shape) {
                Cloth.NONE -> Form(side = barSide.toFloat(), below = -120.dp.toPx(), round = round)

                Cloth.BAR -> {
                    val lift = if (hasNotch && !isLow) NOTCH_LIFT.toPx() else 0f
                    val side = if (isLow) ((height - held.height) / 2f - 4.dp.toPx()).coerceAtLeast(6.dp.toPx()) else barSide.toFloat()
                    val body = (if (isLow) held.width else held.height) + gap - lift
                    Form(body, 0f, side, gap.toFloat(), 30.dp.toPx(), if (lift > 0) 1f else 0f)
                }

                Cloth.TIED, Cloth.SHEET -> if (isLow) {
                    Form(held.width + 16.dp.toPx(), below = -round, round = round)
                } else if (shape == Cloth.SHEET) {
                    Form((held.height + rim).toFloat(), below = -round, round = round)
                } else {
                    // The text above the potli comes first, and the potli gets the rest.
                    val text = pageParts.maxOf { it.maxIntrinsicHeight(width) } - padding.bottom.roundToPx()
                    val neck = (height - held.height - text).toFloat().coerceIn(SMALLEST_POTLI.toPx(), LARGEST_POTLI.toPx())
                    Form(held.height.toFloat(), neck, below = -round, round = round)
                }
            }
            goal.line = when {
                isLow -> {
                    // Without a bar, what is held keeps clear of the status bar by itself.
                    val above = (height - held.height) / 2f + if (isBar) 1.dp.toPx() else bars.getTop(this) - 2.dp.toPx()
                    val end = width - if (isBar) gap else right
                    TimeLine(width - atSide + LINE_MARGIN.toPx(), end - LINE_MARGIN.toPx(), above)
                }

                shape == Cloth.NONE -> {
                    val start = barSide + LINE_MARGIN.toPx()
                    TimeLine(start, width - start, height - held.height - 2.dp.toPx())
                }

                // It lies on the cloth and moves with it.
                else -> null
            }

            val top = when {
                isLow -> maxOf(bottom, typing)
                shape == Cloth.NONE -> held.height
                else -> (goal.form.body + goal.form.neck).roundToInt()
            }
            val margin = 16.dp.roundToPx()
            val floating = above?.let {
                // Not before the potli is out of the way.
                val content = @Composable { Box(Modifier.graphicsLayer { alpha = (reveal * 4 - 3).coerceIn(0f, 1f) }) { it() } }
                subcompose(Part.ABOVE, content).single().measure(Constraints.fixedWidth(width - 2 * margin - atSide))
            }
            val floor = maxOf(top + if (hasNotch && !isLow) NOTCH_LIFT.roundToPx() else 0, typing) + 8.dp.roundToPx()
            padding.bottom = when {
                floating != null && floating.height > 0 -> floor + floating.height + 8.dp.roundToPx()
                isBar && !isLow -> floor
                else -> top
            }.toDp()

            val whole = Constraints.fixed(width, height)
            val pages = pageParts.map { it.measure(whole) }
            val drawn = subcompose(Part.DRAWING, drawing).single().measure(whole)
            layout(width, height) {
                pages.forEach { it.place(0, 0) }
                drawn.place(0, 0)
                if (isLow) {
                    held.place(width - atSide, (height - held.height) / 2)
                } else {
                    held.place((width - held.width) / 2, height - gap - held.height)
                }
                floating?.place(margin, height - floor - floating.height)
            }
        }
    }
}

val LocalPotli = staticCompositionLocalOf<PotliState> { error("There is no potli") }

/** See [PotliState.Page]. */
@Composable
fun ClothPage(
    job: Any,
    shape: Cloth,
    cloth: @Composable ColumnScope.() -> Unit,
    above: (@Composable () -> Unit)? = null,
    hasNotch: Boolean = false,
    beads: Beads = Beads.None,
    barWidth: Dp = 460.dp,
    sideWidth: Dp = 340.dp,
    page: @Composable (PaddingValues) -> Unit,
) = LocalPotli.current.Page(job, shape, cloth, above, hasNotch, beads, barWidth, sideWidth, page)

/** Overshoots a little before it comes to rest. */
private val settle = CubicBezierEasing(0.3f, 0f, 0.2f, 1.06f)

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

/** Android's own buttons or line at the lower edge are light on the cloth and dark on a light page. */
@Composable
private fun NavigationButtons(isOnCloth: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    LaunchedEffect(isOnCloth, isLight) {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = isLight && !isOnCloth
    }
}

/**
 * Goes back with Android's gesture, a swipe from the edge of the screen, and with the back button. The page follows the
 * finger, so that one can see what happens and still change one's mind.
 */
@Composable
fun SwipeBack(enabled: Boolean = true, onBack: () -> Unit) {
    val potli = LocalPotli.current
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect {
                potli.swipeSide = if (it.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                potli.swipe = it.progress
            }
            onBack()
        } finally {
            potli.endSwipe()
        }
    }
}

private fun Modifier.followsBack(potli: PotliState) = graphicsLayer {
    scaleX = 1 - 0.1f * potli.swipe
    scaleY = scaleX
    translationX = potli.swipeSide * potli.swipe * 14.dp.toPx()
}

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

/** The tied potli needs this much height for its neck, and looks best with a lot more. */
private val SMALLEST_POTLI = 104.dp
private val LARGEST_POTLI = 370.dp

/** Between the ends of the bar and its tabs. */
internal val TABS_MARGIN = 6.dp

/** How far the + stands above the bar. */
internal val NOTCH_LIFT = 20.dp
private const val NOTCH_HALF = 52
private const val NOTCH_DEPTH = 37

private enum class Part { CLOTH, DRAWING, PAGE, ABOVE }

/** Written while measuring, read while drawing. The [line] is null when it follows the top edge of the cloth. */
private class ClothGoal {
    var form by mutableStateOf(Form())
    var line by mutableStateOf<TimeLine?>(null)
}

/** Where a line of time runs: from [start] to [end], [y] below the top of the screen. */
private data class TimeLine(val start: Float, val end: Float, val y: Float)

/** Between the ends of the cloth and the line of time on it. */
private val LINE_MARGIN = 26.dp

private val swap = Matrix().apply {
    values[Matrix.ScaleX] = 0f
    values[Matrix.ScaleY] = 0f
    values[Matrix.SkewX] = 1f
    values[Matrix.SkewY] = 1f
}

private class Shadow(colour: Color) {
    val paint = Paint().apply {
        isAntiAlias = true
        color = colour.copy(alpha = 0.34f).toArgb()
    }
    private var blur = 0f

    fun withBlur(size: Float) = paint.apply {
        if (blur != size) {
            blur = size
            maskFilter = BlurMaskFilter(size, BlurMaskFilter.Blur.NORMAL)
        }
    }
}

/** The bar and the sheet: a rounded shape in the colour of the cloth, a little darker towards its lower edge. */
private fun DrawScope.drawCloth(colours: ClothColours, area: Size, form: Form, shadow: Shadow) {
    val dp = density
    val top = area.height - form.body
    val bottom = area.height - form.below
    val left = form.side
    val right = area.width - form.side
    if (form.body < 1 || bottom - top < 1) return
    val round = minOf(form.round, (bottom - top) / 2, (right - left) / 2)
    if (form.below > 0) {
        drawIntoCanvas {
            val inset = 6 * dp
            it.nativeCanvas.drawRoundRect(
                left + inset,
                top + 14 * dp,
                right - inset,
                bottom + 8 * dp,
                round,
                round,
                shadow.withBlur(14 * dp),
            )
        }
    }
    val outline = Path().apply {
        moveTo(left, top + round)
        arcTo(Rect(left, top, left + 2 * round, top + 2 * round), 180f, 90f, false)
        if (form.notch > 0) {
            val middle = area.width / 2
            val half = NOTCH_HALF * dp
            val deepest = top + NOTCH_DEPTH * dp * form.notch
            lineTo(middle - half, top)
            cubicTo(middle - half * 0.52f, top, middle - half * 0.72f, deepest, middle, deepest)
            cubicTo(middle + half * 0.72f, deepest, middle + half * 0.52f, top, middle + half, top)
        }
        lineTo(right - round, top)
        arcTo(Rect(right - 2 * round, top, right, top + 2 * round), 270f, 90f, false)
        lineTo(right, bottom - round)
        arcTo(Rect(right - 2 * round, bottom - 2 * round, right, bottom), 0f, 90f, false)
        lineTo(left + round, bottom)
        arcTo(Rect(left, bottom - 2 * round, left + 2 * round, bottom), 90f, 90f, false)
        close()
    }
    drawPath(outline, colours.brush(top, bottom))
    // Light falls on its upper edge.
    val light = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), top, top + 26 * dp)
    drawPath(outline, light, style = Stroke(1.2f * dp))
}

private fun ClothColours.brush(top: Float, bottom: Float) = Brush.verticalGradient(listOf(cloth, lerp(cloth, dark, 0.7f)), top, bottom)

/** The line of the cord around the neck of the potli. Without a knot it lies along the top edge of the cloth. */
private class Cord(area: Size, form: Form, tie: Float, val pull: Float, tightness: Float, dp: Float) {
    val middle = area.width / 2 + pull * tie
    val top = area.height - form.body - form.neck
    val half = lerp(area.width / 2 - form.side, 62 * dp * (1 - 0.48f * tightness), tie)
    val sag = 18 * dp * tie * (1 + 0.4f * tightness)
    val y = top + form.neck * 0.35f * tie

    /** The size of the tied potli compared with the drawing it comes from. */
    val scale = form.neck * 0.35f / (122 * dp)

    fun height(x: Float): Float {
        val part = ((x - (middle - half)) / (2 * half)).coerceIn(0f, 1f)
        return y + 2 * part * (1 - part) * sag
    }
}

/** The dips and tips along the gathered opening: where they are between -1 and 1, and how high above the cord. */
private val dips = listOf(-1f to 90f, -0.72f to 94f, -0.4f to 100f, 0f to 104f, 0.4f to 100f, 0.72f to 94f, 1f to 90f)
private val tips = listOf(-0.87f to 109f, -0.6f to 117f, -0.22f to 124f, 0.22f to 124f, 0.6f to 117f, 0.87f to 109f)

private fun DrawScope.drawPotli(colours: ClothColours, area: Size, form: Form, cord: Cord, tie: Float, tightness: Float) {
    val dp = density
    val left = cord.middle - cord.half
    val right = cord.middle + cord.half
    val scale = cord.scale
    val bottom = area.height - form.below
    // On its way to a bar, the cloth gets the sides and corners of one.
    val frame = Path().apply {
        addRoundRect(
            RoundRect(form.side, cord.top - 60 * dp * tie, area.width - form.side, bottom, CornerRadius(form.round)),
        )
    }
    clipPath(frame) {
        drawOpening(colours, cord, tie, tightness, scale)

        // The body. Below the neck it widens until it fills the screen, and when the cord is pulled it puffs up.
        val shoulder = form.neck * 0.65f * tie
        val puff = shoulder * 0.2f * tightness
        val body = Path().apply {
            val spread = 30 * dp * tie
            val edge = form.side * (1 - tie)
            val upper = cord.y + shoulder * 0.38f - puff
            val lower = cord.y + shoulder * 0.32f - puff
            moveTo(left, cord.y)
            cubicTo(left - 10 * dp * tie, upper, edge - 4 * dp * tie, lower, edge - spread, cord.y + shoulder)
            lineTo(edge - spread, area.height + form.round)
            lineTo(area.width - edge + spread, area.height + form.round)
            lineTo(area.width - edge + spread, cord.y + shoulder)
            cubicTo(area.width - edge + 4 * dp * tie, lower, right + 10 * dp * tie, upper, right, cord.y)
            quadraticTo(cord.middle, cord.y + cord.sag, left, cord.y)
            close()
        }
        drawPath(body, colours.brush(cord.y, area.height))
        val shine = Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.16f * tie.coerceAtMost(1f)), Color.Transparent),
            Offset(area.width * 0.3f, cord.y + shoulder * 0.75f),
            (area.width * 0.46f).coerceAtLeast(1f),
        )
        drawPath(body, shine)
        drawFolds(colours, cord, shoulder, tie)
    }
    val visible = ((tie - 0.5f) * 2).coerceIn(0f, 1f)
    if (visible > 0) {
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
    // The cord falls off while the mouth opens.
    drawPath(line, colours.cord, (tie * 1.6f - 0.2f).coerceIn(0f, 1f), Stroke(3.6f * dp, cap = StrokeCap.Round))
}

/** The gathered opening above the cord. Without the knot nothing is left of it. */
private fun DrawScope.drawOpening(colours: ClothColours, cord: Cord, tie: Float, tightness: Float, scale: Float) {
    val dp = density
    val left = cord.middle - cord.half
    val right = cord.middle + cord.half
    val half = lerp(cord.half, 106 * dp * scale.coerceIn(0.85f, 1.1f) * (1 - 0.1f * tightness), tie)
    val stretch = scale * dp * (1 + 0.1f * tightness)
    fun x(place: Float) = cord.middle + place * half
    fun y(above: Float) = lerp(cord.top, cord.y - above * stretch, tie)
    val side = lerp(1f, 0.8f, tie)
    val opening = Path().apply {
        moveTo(left, cord.y)
        cubicTo(left, cord.y - 14 * dp * scale, x(-side), y(50f), x(-1f), y(90f))
        for (index in tips.indices) {
            val (tip, tipHeight) = tips[index]
            val (dip, dipHeight) = dips[index + 1]
            quadraticTo(x(tip), y(tipHeight), x(dip), y(dipHeight))
        }
        cubicTo(x(side), y(50f), right, cord.y - 14 * dp * scale, right, cord.y)
        quadraticTo(cord.middle, cord.y + cord.sag, left, cord.y)
        close()
    }
    drawPath(opening, lerp(colours.cloth, colours.dark, tie.coerceIn(0f, 1f)))
    val visible = ((tie - 0.5f) * 2).coerceIn(0f, 1f)
    if (visible == 0f) return
    for ((bottom, top) in listOf(-0.68f to -0.72f, -0.34f to -0.38f, 0f to 0f, 0.34f to 0.38f, 0.68f to 0.72f)) {
        val fold = Path().apply {
            moveTo(cord.middle + bottom * cord.half, cord.y)
            quadraticTo(cord.middle + bottom * cord.half * 1.1f, cord.y - 40 * stretch, x(top), cord.y - 82 * stretch)
        }
        drawPath(fold, colours.cloth, visible, Stroke(2.4f * dp, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawFolds(colours: ClothColours, cord: Cord, shoulder: Float, tie: Float) {
    val dp = density
    val visible = ((tie - 0.5f) * 2).coerceIn(0f, 1f)
    if (visible == 0f) return
    val length = shoulder / (224 * dp)
    val spread = cord.half / (62 * dp)
    for ((from, to, down) in folds) {
        val fold = Path().apply {
            val start = cord.y + 12 * dp
            moveTo(cord.middle + from * spread * dp, start)
            cubicTo(
                cord.middle + from * 1.05f * spread * dp,
                start + 38 * dp * length,
                cord.middle + to * 0.6f * dp,
                start + 68 * dp * length,
                cord.middle + to * 0.8f * dp,
                start + down * dp * length,
            )
        }
        drawPath(fold, colours.dark, visible, Stroke(2.2f * dp, cap = StrokeCap.Round))
    }
}

private val folds = listOf(
    Triple(-46f, -150f, 104f),
    Triple(-30f, -96f, 136f),
    Triple(-14f, -40f, 120f),
    Triple(14f, 34f, 142f),
    Triple(30f, 100f, 112f),
    Triple(46f, 152f, 138f),
)

/** Where the beads are. A line of time follows the cloth unless it is [fixed], and [track] is the colour of its empty part. */
private class BeadLine(
    val area: Size,
    private val form: Form,
    private val cord: Cord,
    private val tie: Float,
    val beads: Beads,
    private val fixed: TimeLine?,
    val track: Color,
) {
    /** The middle of each bead, from the left edge. */
    fun places(density: Float): List<Float> = when (beads) {
        Beads.None -> emptyList()

        is Beads.Tab -> {
            val start = form.side + TABS_MARGIN.value * density
            listOf(start + (area.width - 2 * start) * (beads.index + 0.5f) / beads.count)
        }

        is Beads.Time -> ends(density).let { (start, end) -> listOf(lerp(start, end, beads.part())) }

        is Beads.Digits -> {
            val count = maxOf(beads.least, beads.typed())
            val gap = minOf(20f, 118f / count) * density * lerp(1f, cord.half / (62 * density), tie.coerceAtMost(1f))
            List(count) { area.width / 2 + (it - (count - 1) / 2f) * gap }
        }
    }

    fun ends(density: Float) = fixed?.let { it.start to it.end }
        ?: (form.side + LINE_MARGIN.value * density).let { it to area.width - it }

    fun height(x: Float, density: Float): Float {
        // Digits are only ever typed on a cloth.
        if (fixed != null && beads !is Beads.Digits) return fixed.y
        val edge = area.height - form.body + if (beads is Beads.Digits) 20 * density else 5 * density
        val away = (abs(x - area.width / 2) / (NOTCH_HALF * density)).coerceAtMost(1f)
        val dip = NOTCH_DEPTH * density * form.notch * (1 - away * away * (3 - 2 * away))
        return lerp(edge + dip, cord.height(x), tie)
    }

    val pull get() = if (beads is Beads.Digits) cord.pull * tie else 0f
}

/** Draws the beads on their way from the places they had, and returns where they are now. */
private fun DrawScope.drawBeads(colours: ClothColours, line: BeadLine, from: List<Float>, progress: Float, pop: Float): List<Float> {
    val beads = line.beads
    val to = line.places(density)
    val typed = (beads as? Beads.Digits)?.typed()
    if (beads is Beads.Time) {
        val (start, end) = line.ends(density)
        val y = line.height(start, density)
        val visible = progress.coerceIn(0f, 1f)
        drawLine(line.track, Offset(start, y), Offset(end, y), 3.dp.toPx(), StrokeCap.Round, alpha = visible)
        drawLine(colours.cord, Offset(start, y), Offset(to[0], y), 3.dp.toPx(), StrokeCap.Round, alpha = visible)
    }
    val places = mutableListOf<Float>()
    for (index in 0 until maxOf(from.size, to.size)) {
        // A bead that is too many slides to the last one that stays, and a new one comes out of the last one there was.
        val start = from.getOrNull(index) ?: from.lastOrNull() ?: to[index]
        val goal = to.getOrNull(index) ?: to.lastOrNull() ?: start
        val x = lerp(start, goal, progress)
        if (index < to.size) places += x
        if (index >= to.size && progress >= 0.98f) continue
        val shown = if (to.isEmpty()) 1 - progress.coerceIn(0f, 1f) else 1f
        val middle = Offset(x + line.pull, line.height(x + line.pull, density))
        if (beads is Beads.Tab) {
            val half = Offset(7.dp.toPx(), 0f)
            drawLine(colours.cord, middle - half, middle + half, 3.5.dp.toPx(), StrokeCap.Round)
        } else if (typed == null || index < typed) {
            val growth = if (typed != null && index == typed - 1) 1 + 0.45f * pop else 1f
            drawCircle(colours.cord, (if (typed == null) 5.dp else 7.5.dp).toPx() * growth * shown, middle)
        } else {
            drawCircle(colours.cloth, 6.5.dp.toPx() * shown, middle)
            drawCircle(colours.cord, 6.5.dp.toPx() * shown, middle, style = Stroke(2.2.dp.toPx()))
        }
    }
    return places
}
