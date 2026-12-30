package cardpotli.core.card

import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.az
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardNumberTest {
    @Test
    fun `published test numbers pass the check digit`() {
        TestCard.entries.forEach { assertTrue(CardNumber.passesLuhn(it.digits), it.name) }
    }

    @Test
    fun `changing any single digit is always caught`() {
        for (card in TestCard.entries) {
            for (index in card.digits.indices) {
                for (replacement in '0'..'9') {
                    if (replacement == card.digits[index]) continue
                    val changed = card.digits.replaceRange(index, index + 1, replacement.toString())
                    assertFalse(CardNumber.passesLuhn(changed), "${card.name} at $index")
                }
            }
        }
    }

    @Test
    fun `empty and non-digit input never passes`() {
        listOf("", " ", "4242 4242", "abcd", "\u0966\u0966").forEach {
            assertFalse(CardNumber.passesLuhn(it), "input '$it'")
        }
    }

    @Test
    fun `cleaning accepts spaces and dashes only`() {
        assertEquals("42424242", CardNumber.digitsOrNull(" 4242-4242 "))
        assertEquals("", CardNumber.digitsOrNull(""))
        assertNull(CardNumber.digitsOrNull("4242x"))
        assertNull(CardNumber.digitsOrNull("\u0967\u0968\u0969"), "only ASCII digits are allowed")
    }

    @Test
    fun `grouping follows the printed layout`() {
        assertEquals("4242 4242 4242 4242", CardNumber.grouped(TestCard.VISA.digits))
        assertEquals("3782 822463 10005", CardNumber.grouped(TestCard.AMEX.digits))
        assertEquals("3622 720627 1667", CardNumber.grouped(TestCard.DINERS_14.digits))
        assertEquals("6205 5000 0000 0000 004", CardNumber.grouped(TestCard.UNIONPAY.digits))
        assertEquals("", CardNumber.grouped(""))
    }

    @Test
    fun `grouping never loses or reorders digits`(): Unit = runBlocking {
        checkAll(Arb.int(0..40), Arb.int(0..9)) { length, seed ->
            val digits = (0 until length).joinToString("") { ((it * 7 + seed) % 10).toString() }
            assertEquals(digits, CardNumber.digitsOrNull(CardNumber.grouped(digits)))
        }
    }

    @Test
    fun `letters are always rejected`(): Unit = runBlocking {
        checkAll(Arb.string(1..30, Codepoint.az())) { assertNull(CardNumber.digitsOrNull(it)) }
    }

    @Test
    fun `last four handles short input`() {
        assertEquals("4242", CardNumber.lastFour(TestCard.VISA.digits))
        assertEquals("12", CardNumber.lastFour("12"))
    }
}
