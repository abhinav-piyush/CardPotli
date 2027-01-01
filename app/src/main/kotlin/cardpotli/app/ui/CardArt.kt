package cardpotli.app.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import cardpotli.core.card.CardColour
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** All pictures are drawn on a card of this size and then scaled. */
private const val WIDTH = 328f
private const val HEIGHT = 207f

/**
 * How a card of one colour looks. Real cards have pictures and lettering of their own, and that is how people find them.
 *
 * @param weight and [width] of the bank's name, see [cardFont]
 * @param ink the colour of the text
 * @param rightInk the colour of what stands at the right side, where some pictures are light
 * @param textWidth how far across the card the text may go
 */
internal class Design(
    val weight: Int,
    val width: Int,
    val goldChip: Boolean,
    val networkAtRight: Boolean,
    val ink: Color = Color.White,
    val rightInk: Color = ink,
    val textWidth: Float = 0.76f,
    val picture: DrawScope.() -> Unit,
)

internal val CardColour.design get() = designs.getValue(this)

private val designs = mapOf(
    CardColour.GREEN to Design(650, 100, goldChip = true, networkAtRight = true) {
        raised(foldBack, Color(0xFF01543B))
        raised(foldFront, Color(0xFF014532))
    },
    CardColour.BLUE to Design(400, 125, goldChip = false, networkAtRight = false) {
        raised(ball, Color(0xFF3A4B9F))
        drawPath(ball, Brush.radialGradient(listOf(Color(0xFF6376CF), Color(0xFF2E3D8A)), Offset(190f, 92f), 190f))
        drawPath(globe, Color(0xFF8D9DE2), style = Stroke(1.3f))
    },
    CardColour.AMBER to Design(800, 78, goldChip = true, networkAtRight = false, rightInk = Color(0xFF7A3608), textWidth = 0.62f) {
        raised(awning, Color(0xFFF7E4C6))
    },
    CardColour.PLUM to Design(700, 112, goldChip = false, networkAtRight = true) { engraved(dots, Color(0xFF5A3665)) },
    CardColour.TEAL to Design(500, 100, goldChip = true, networkAtRight = false) {
        engraved(waves, Color(0xFF3B9BA6), Stroke(1f))
    },
    CardColour.WINE to Design(750, 92, goldChip = false, networkAtRight = false) {
        for ((index, colour) in listOf(0xFF7A2342, 0xFFB84F75, 0xFF5F1732).withIndex()) raised(tiles[index], Color(colour))
    },
    CardColour.NAVY to Design(500, 122, goldChip = true, networkAtRight = true, ink = Color(0xFFF0D7A4)) {
        val gold = Color(0xFFE8C98A)
        drawRoundRect(gold, Offset(5f, 5f), Size(318f, 197f), CornerRadius(7.5f), Stroke(1.6f))
        drawLine(gold, Offset(196f, 5f), Offset(196f, 202f), 1.6f)
        drawLine(gold, Offset(201f, 5f), Offset(201f, 202f), 0.7f)
    },
    CardColour.COCOA to Design(700, 82, goldChip = true, networkAtRight = true) {
        engraved(contours, Color(0xFFA9826F), Stroke(1.3f))
    },
    CardColour.SLATE to Design(350, 115, goldChip = false, networkAtRight = false) {
        for ((alpha, lines) in steel) drawPath(lines, if (alpha > 0) Color.White else Color.Black, abs(alpha), Stroke(1.2f))
        drawLine(Color(0xFF2C363C), Offset(0f, 150f), Offset(WIDTH, 150f), 1.2f)
        drawLine(Color(0xFF93A1A9), Offset(0f, 151.3f), Offset(WIDTH, 151.3f), 0.8f)
    },
    // Its picture is the first letter of the bank, see CardFront.
    CardColour.INK to Design(400, 100, goldChip = false, networkAtRight = false) {},
)

/** Draws [path] as a layer of its own. Its shadow is three thin layers, which are much quicker to draw than a blur. */
private fun DrawScope.raised(path: Path, colour: Color) {
    for (step in 3 downTo 1) translate(-0.9f * step, 1.5f * step) { drawPath(path, Color.Black, 0.13f) }
    drawPath(path, colour)
}

/** Draws [path] as if it were pressed into the plastic. */
private fun DrawScope.engraved(path: Path, colour: Color, style: DrawStyle = Fill) {
    translate(0.5f, 1.2f) { drawPath(path, Color.White, 0.16f, style) }
    drawPath(path, colour, style = style)
}

private val ball = Path().apply { addOval(Rect(Offset(222f, 152f), 122f)) }

private val foldBack = polygon(214f, 0f, WIDTH, 0f, WIDTH, HEIGHT, 92f, HEIGHT)
private val foldFront = polygon(262f, 0f, WIDTH, 0f, WIDTH, HEIGHT, 206f, HEIGHT)

private fun polygon(vararg places: Float) = Path().apply {
    moveTo(places[0], places[1])
    for (index in 2 until places.size step 2) lineTo(places[index], places[index + 1])
    close()
}

private val globe by lazy {
    Path().apply {
        for (part in listOf(0f, 0.3f, 0.58f, 0.82f, 1f)) addOval(Rect(222 - 122 * part, 30f, 222 + 122 * part, 274f))
        for (part in listOf(-0.75f, -0.4f, 0f, 0.4f)) {
            val half = 122 * sqrt(1 - part * part)
            moveTo(222 - half, 152 + 122 * part)
            lineTo(222 + half, 152 + 122 * part)
        }
    }
}

private val awning by lazy {
    Path().apply {
        moveTo(WIDTH, 0f)
        lineTo(238f, 0f)
        for (row in 0 until 9) arcTo(Rect(226.5f, row * 23f, 249.5f, (row + 1) * 23f), 270f, -180f, false)
        lineTo(WIDTH, HEIGHT)
        close()
    }
}

private val dots by lazy {
    Path().apply {
        for (row in 0 until 20) {
            val y = row * 11f
            var x = row % 2 * 5.5f
            while (x < WIDTH + 7) {
                val size = ((x / WIDTH * 0.8f + y / HEIGHT * 0.62f - 0.42f) * 7.2f).coerceAtMost(6.4f)
                if (size > 0.2f) addOval(Rect(Offset(x, y), size))
                x += 11
            }
        }
    }
}

private val waves by lazy {
    Path().apply {
        for (line in 0 until 22) {
            for (x in 0..WIDTH.toInt() step 6) {
                val swell = sin(x / WIDTH * PI.toFloat() * 1.5f + 0.5f)
                val y = 112 + sin(x / 38f + line * 0.14f) * (74 - line * 5.2f) * swell + line * 2.2f
                if (x == 0) moveTo(0f, y) else lineTo(x.toFloat(), y)
            }
        }
    }
}

/** Quarter circles in a grid, one path for each of three colours. */
private val tiles by lazy {
    val turns = listOf(0, 1, 2, 3, 1, 2, 0, 1, 3, 0, 1, 2)
    val paths = List(3) { Path() }
    for ((index, turn) in turns.withIndex()) {
        val left = 166 + index % 3 * 54f
        val top = index / 3 * 54f - 4
        val corner = when (turn) {
            0 -> Offset(left, top)
            1 -> Offset(left + 54, top)
            2 -> Offset(left + 54, top + 54)
            else -> Offset(left, top + 54)
        }
        paths[(index * 2 + index / 3) % 3].apply {
            moveTo(corner.x, corner.y)
            arcTo(Rect(corner, 54f), turn * 90f, 90f, false)
            close()
        }
    }
    paths
}

private val contours by lazy {
    Path().apply {
        for (line in 1 until 13) {
            for (degrees in 0 until 360 step 8) {
                val angle = degrees * PI.toFloat() / 180
                val far = line * 17 * (1 + 0.2f * sin(3 * angle + line * 0.12f) + 0.12f * cos(5 * angle - line * 0.2f))
                val x = 238 + far * 1.25f * cos(angle)
                val y = 96 + far * 0.86f * sin(angle)
                if (degrees == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
}

/** Brushed lines, sorted into a few strengths. Above zero they are white, below black. */
private val steel by lazy {
    val random = Random(77)
    val strengths = listOf(-0.11f, -0.06f, 0.05f, 0.1f)
    val lines = strengths.map { Path() }
    var y = 0f
    while (y < HEIGHT) {
        lines[random.nextInt(lines.size)].apply {
            moveTo(0f, y)
            lineTo(WIDTH, y)
        }
        y += 1.5f
    }
    strengths.zip(lines)
}

private val chipLines by lazy {
    Path().apply {
        for (y in listOf(11f, 21f)) {
            moveTo(0f, y)
            lineTo(13f, y)
            moveTo(29f, y)
            lineTo(42f, y)
        }
        for ((from, to) in listOf(0f to 11f, 32f to 21f)) {
            moveTo(13f, from)
            lineTo(13f, to + (from - to) * 0.36f)
            quadraticTo(13f, to, 17f, to)
            lineTo(25f, to)
            quadraticTo(29f, to, 29f, to + (from - to) * 0.36f)
            lineTo(29f, from)
        }
        moveTo(13f, 11f)
        lineTo(13f, 21f)
        moveTo(29f, 11f)
        lineTo(29f, 21f)
    }
}

/** Runs [draw] on a card of [WIDTH] by [HEIGHT]. */
internal inline fun DrawScope.onCard(draw: DrawScope.() -> Unit) = scale(size.width / WIDTH, size.width / WIDTH, Offset.Zero, draw)

/** The chip in its place on the front. */
internal fun DrawScope.drawChip(isGold: Boolean) = translate(36f, 80f) {
    raised(chip, if (isGold) Color(0xFFDDB765) else Color(0xFFCDD1D6))
    drawPath(chip, if (isGold) gold else silver)
    drawPath(chipLines, if (isGold) Color(0xFF7C5B1C) else Color(0xFF5D646B), style = Stroke(1.1f))
}

private val chip = Path().apply { addRoundRect(RoundRect(0f, 0f, 42f, 32f, CornerRadius(6f))) }
private val gold = Brush.linearGradient(listOf(Color(0xFFF6DEA0), Color(0xFFDDB765), Color(0xFFB98B3A)), Offset.Zero, Offset(42f, 32f))
private val silver = Brush.linearGradient(listOf(Color(0xFFF2F4F6), Color(0xFFCDD1D6), Color(0xFF9AA2AA)), Offset.Zero, Offset(42f, 32f))

private val twist = PathEffect.dashPathEffect(floatArrayOf(1.8f, 4.2f))
private val loops = listOf(Offset(-27f, 34f) to 4f, Offset(22f, 44f) to -5f)

/** The cord that ties a card with its own lock. */
internal fun DrawScope.drawCord(colours: ClothColours) = translate(246f, 0f) {
    val shade = Color.Black.copy(alpha = 0.3f)

    fun cord(path: Path) {
        drawPath(path, shade, style = Stroke(9f, cap = StrokeCap.Round))
        drawPath(path, colours.cord, style = Stroke(6f, cap = StrokeCap.Round))
        drawPath(path, colours.cordDark, style = Stroke(6f, pathEffect = twist))
    }
    cord(cordLine)
    for ((path, loop) in cordEnds.zip(loops)) {
        cord(path)
        val (end, tilt) = loop
        translate(end.x, 88 + end.y) {
            rotate(tilt, Offset.Zero) {
                drawPath(tassel, colours.cord)
                for (x in listOf(-3.5f, 0f, 3.5f)) drawLine(colours.cordDark, Offset(x, 8f), Offset(x * 1.2f, 24f), 1.2f)
                drawCircle(colours.cord, 6f, Offset(0f, 1f))
                drawCircle(colours.cordDark, 6f, Offset(0f, 1f), style = Stroke(1.2f))
            }
        }
    }
    for ((colour, style) in listOf(colours.cord to Fill, colours.cordDark to Stroke(1.4f))) {
        drawRoundRect(colour, Offset(-9f, 80f), Size(18f, 16f), CornerRadius(6f), style)
    }
}

private val cordLine by lazy { polygonLine(0f, -6f, 0f, HEIGHT + 6) }
private val cordEnds by lazy {
    listOf(
        Path().apply {
            moveTo(0f, 88f)
            cubicTo(-20f, 84f, -30f, 98f, -27f, 120f)
        },
        Path().apply {
            moveTo(0f, 88f)
            cubicTo(18f, 86f, 26f, 102f, 22f, 130f)
        },
    )
}
private val tassel by lazy { polygon(-5f, 5f, -7f, 24f, 7f, 24f, 5f, 5f) }

private fun polygonLine(vararg places: Float) = Path().apply {
    moveTo(places[0], places[1])
    for (index in 2 until places.size step 2) lineTo(places[index], places[index + 1])
}

/** The strip for the signature on the back has fine lines, so that nothing can be rubbed out. */
internal fun DrawScope.drawSignatureStrip() {
    drawRoundRect(Color(0xFFF5F1E6), cornerRadius = CornerRadius(3 * density))
    val step = 11 * density
    clipRect {
        var x = -size.height * 0.3f
        while (x < size.width) {
            drawLine(Color(0xFFDFD7C2), Offset(x, size.height), Offset(x + size.height * 0.3f, 0f), 1.2f * density)
            x += step
        }
    }
}
