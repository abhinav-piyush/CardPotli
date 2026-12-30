package cardpotli.core.card

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

class CardColourTest {
    /** WCAG contrast of white text on [rgb]. */
    private fun contrastWithWhite(rgb: Int): Double {
        val (red, green, blue) = listOf(16, 8, 0).map {
            val part = (rgb shr it and 0xFF) / 255.0
            if (part <= 0.04045) part / 12.92 else ((part + 0.055) / 1.055).pow(2.4)
        }
        return 1.05 / (0.2126 * red + 0.7152 * green + 0.0722 * blue + 0.05)
    }

    @Test
    fun `white text is readable on every card colour`() {
        for (colour in CardColour.entries) {
            for (rgb in colour.front.toList() + colour.back.toList()) {
                assertTrue(
                    contrastWithWhite(rgb) >= 4.5,
                    "$colour ${rgb.toHexString()}",
                )
            }
        }
    }
}
