package cardpotli.core.vault

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockRulesTest {
    @Test
    fun `a password needs letters and digits`() {
        for (password in listOf("tea4two", "abc123", "\u0915\u0916\u0917123")) assertTrue(PasswordRules.isAccepted(password), password)
        for (password in listOf("", "ab123", "abcdef", "123456", "a1".repeat(33))) assertFalse(PasswordRules.isAccepted(password), password)
    }

    @Test
    fun `the same password from another keyboard gives the same bytes`() {
        val asOne = "caf\u00E9 42"
        val asTwo = "cafe\u0301 42"
        assertContentEquals(asOne.encodeToByteArray(), PasswordRules.toBytes(asOne))
        assertContentEquals(asOne.encodeToByteArray(), PasswordRules.toBytes(asTwo))
        // The rules look at the same form, so a long password is not accepted on one keyboard and refused on another.
        val letters = "\u00E9".repeat(63) + "1"
        assertTrue(PasswordRules.isAccepted(letters))
        assertTrue(PasswordRules.isAccepted(letters.replace("\u00E9", "e\u0301")))
    }

    @Test
    fun `different passwords give different bytes, without extra bytes at the end`() {
        val passwords = listOf("tea4two", "Tea4two", "tea4two ", " tea4two", "\u0915\u0916\u0917123", "\uD83D\uDE00abc123")
        assertEquals(passwords.size, passwords.map { PasswordRules.toBytes(it).toList() }.toSet().size)
        for (password in passwords) assertContentEquals(password.encodeToByteArray(), PasswordRules.toBytes(password))
        // The text of a password box is not a String.
        assertContentEquals("tea4two".encodeToByteArray(), PasswordRules.toBytes(StringBuilder("tea4two")))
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
