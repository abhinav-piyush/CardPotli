package cardpotli.core.vault

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockRulesTest {
    private fun obvious(pin: String) = PinRules.isObvious(pin.encodeToByteArray())

    @Test
    fun `obvious PINs are refused`() {
        val pins = listOf(
            "000000", "111111", "123456", "234567", "654321", "987654", "567890", "012345", "098765", "121212",
            "123123", "112233", "998877", "111222", "101010", "112112", "147258", "159753", "789456", "12341234", "1234567890",
        )
        for (pin in pins) assertTrue(obvious(pin), pin)
    }

    @Test
    fun `ordinary PINs are accepted`() {
        for (pin in listOf("274951", "830264", "190587", "402938", "77301942", "1235813", "605190")) assertFalse(obvious(pin), pin)
    }

    @Test
    fun `few of the possible PINs are refused`() {
        val refused = (0..999_999).count { obvious(it.toString().padStart(6, '0')) }
        assertTrue(refused in 1_000..10_000, "$refused of 1,000,000 are refused")
    }

    @Test
    fun `a password needs letters and digits`() {
        for (password in listOf("tea4two", "abc123", "\u0915\u0916\u0917123")) assertTrue(PasswordRules.isAccepted(password), password)
        for (password in listOf("", "ab123", "abcdef", "123456", "a1".repeat(33))) assertFalse(PasswordRules.isAccepted(password), password)
    }

    @Test
    fun `waits grow after four wrong tries`() {
        var attempts = Attempts.NONE
        val waits = List(10) {
            attempts = attempts.afterFailure(uptime = 1_000, boot = 7)
            attempts.waitLeft(uptime = 1_000, boot = 7) / 1_000
        }
        assertEquals(listOf<Long>(0, 0, 0, 30, 60, 300, 900, 3600, 3600, 3600), waits)
    }

    @Test
    fun `tries left are counted down`() {
        assertEquals(4, Attempts.NONE.triesLeft)
        assertEquals(3, Attempts.NONE.afterFailure(0, 1).triesLeft)
        assertEquals(0, Attempts(9, 0, 1).triesLeft)
    }

    @Test
    fun `a wait ends with time and cannot be skipped by restarting`() {
        val attempts = Attempts(failures = 4, at = 500_000, boot = 7)
        assertEquals(10_000, attempts.waitLeft(uptime = 520_000, boot = 7))
        assertEquals(0, attempts.waitLeft(uptime = 530_000, boot = 7))
        assertEquals(25_000, attempts.waitLeft(uptime = 5_000, boot = 8))
        assertEquals(0, attempts.waitLeft(uptime = 31_000, boot = 8))
        assertEquals(30_000, attempts.waitLeft(uptime = 100, boot = 7))
    }

    @Test
    fun `attempts survive saving, and damaged ones are not free`() {
        val read = Attempts.decode(Attempts(5, 123, 7).encode())
        assertEquals("5 123 7", read.encode())
        for (text in listOf("", "x", "-1 0 0", "1 2", "9999999999 0 0")) assertEquals(0, Attempts.decode(text).triesLeft, text)
    }
}
