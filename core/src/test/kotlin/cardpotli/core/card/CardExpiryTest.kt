package cardpotli.core.card

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardExpiryTest {
    @Test
    fun `reads and writes every month of the century`() {
        var expiry = YearMonth.of(2000, 1)
        while (expiry.year < 2100) {
            assertEquals(expiry, CardExpiry.parseOrNull(CardExpiry.format(expiry)))
            expiry = expiry.plusMonths(1)
        }
    }

    @Test
    fun `rejects anything that is not MM slash YY`() {
        listOf("", "00/30", "13/30", "1/30", "01/3", "01/2030", "0130", "01-30", " 01/30", "aa/bb", "\u0966\u0967/30")
            .forEach { assertNull(CardExpiry.parseOrNull(it), "'$it'") }
    }

    @Test
    fun `a card is valid through the last day of its month`() {
        val expiry = YearMonth.of(2028, 2)
        assertEquals(ExpiryStatus.EXPIRES_SOON, CardExpiry.status(expiry, LocalDate.of(2028, 2, 29)))
        assertEquals(ExpiryStatus.EXPIRED, CardExpiry.status(expiry, LocalDate.of(2028, 3, 1)))
    }

    @Test
    fun `the expiry warning starts 60 days before`() {
        val expiry = YearMonth.of(2027, 3)
        assertEquals(ExpiryStatus.VALID, CardExpiry.status(expiry, LocalDate.of(2027, 1, 29)))
        assertEquals(ExpiryStatus.EXPIRES_SOON, CardExpiry.status(expiry, LocalDate.of(2027, 1, 30)))
    }
}
