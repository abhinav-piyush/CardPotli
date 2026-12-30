package cardpotli.core.backup

import cardpotli.core.SAMPLE_CODE
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RecoveryCodeTest {
    private val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    @Test
    fun `a new code is seven groups of four and can be typed back`() {
        repeat(200) {
            val code = RecoveryCode.generate()
            assertTrue(Regex("([$alphabet]{4}-){6}[$alphabet]{4}").matches(code.display()))
            assertTrue(assertIs<ParsedCode.Valid>(RecoveryCode.parse(code.display())).code.sameAs(code))
        }
    }

    @Test
    fun `new codes do not repeat`() {
        assertEquals(1000, List(1000) { RecoveryCode.generate().display() }.toSet().size)
    }

    @Test
    fun `every character is equally likely`() {
        val everyByteInTurn = object : SecureRandom() {
            private var next = 0
            override fun nextBytes(bytes: ByteArray) = bytes.indices.forEach { bytes[it] = next++.toByte() }
        }
        // 128 codes of 26 characters use each of the 256 byte values exactly 13 times.
        val counts = List(128) { RecoveryCode.generate(everyByteInTurn).secret().decodeToString() }
            .joinToString("").groupingBy { it }.eachCount()
        assertEquals(alphabet.associateWith { 104 }, counts)
    }

    @Test
    fun `case, spacing and lookalike letters are forgiven`() {
        val sloppy = listOf(
            SAMPLE_CODE.lowercase(),
            SAMPLE_CODE.replace("-", ""),
            SAMPLE_CODE.replace('-', ' '),
            SAMPLE_CODE.replace('-', '\u2013'),
            "  $SAMPLE_CODE\n",
            SAMPLE_CODE.replace('0', 'O').replace('1', 'I'),
            SAMPLE_CODE.replace('0', 'o').replace('1', 'l'),
        )
        for (typed in sloppy) {
            val parsed = assertIs<ParsedCode.Valid>(RecoveryCode.parse(typed), typed)
            assertEquals(SAMPLE_CODE, parsed.code.display())
        }
    }

    @Test
    fun `wrong lengths and characters are named`() {
        assertEquals(ParsedCode.Invalid.WRONG_LENGTH, RecoveryCode.parse(""))
        assertEquals(ParsedCode.Invalid.WRONG_LENGTH, RecoveryCode.parse(SAMPLE_CODE.dropLast(1)))
        assertEquals(ParsedCode.Invalid.WRONG_LENGTH, RecoveryCode.parse(SAMPLE_CODE + "0"))
        assertEquals(ParsedCode.Invalid.WRONG_LENGTH, RecoveryCode.parse("0".repeat(100_000)))
        for (char in "Uu!*\u0967\uFF11\u0131") {
            assertEquals(ParsedCode.Invalid.UNKNOWN_CHARACTER, RecoveryCode.parse(char + SAMPLE_CODE.drop(1)))
        }
    }

    @Test
    fun `typing mistakes are nearly always caught`() {
        val code = SAMPLE_CODE.replace("-", "")
        val oneWrong = code.indices.flatMap { at ->
            alphabet.filter { it != code[at] }.map { code.replaceRange(at, at + 1, it.toString()) }
        }
        val swapped = (0 until code.lastIndex).map { code.substring(0, it) + code[it + 1] + code[it] + code.substring(it + 2) }
        val missed = (oneWrong + swapped).count { RecoveryCode.parse(it) != ParsedCode.Invalid.TYPING_MISTAKE }
        // Two check characters miss about 1 mistake in 1,024, so about 1 of these 895.
        assertTrue(missed <= 4, "$missed mistakes were missed")
    }

    @Test
    fun `the code does not appear in toString`() {
        val parsed = assertIs<ParsedCode.Valid>(RecoveryCode.parse(SAMPLE_CODE))
        assertEquals("RecoveryCode(hidden)", parsed.code.toString())
        assertFalse(parsed.toString().contains("0123"))
    }
}
