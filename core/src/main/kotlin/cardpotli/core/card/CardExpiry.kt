package cardpotli.core.card

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class ExpiryStatus { VALID, EXPIRES_SOON, EXPIRED }

object CardExpiry {
    private const val SOON_DAYS = 60L
    private val pattern = Regex("(0[1-9]|1[0-2])/([0-9]{2})")

    /** Reads MM/YY. Two-digit years always mean 20YY. */
    fun parseOrNull(text: String): YearMonth? {
        val (month, year) = pattern.matchEntire(text)?.destructured ?: return null
        return YearMonth.of(2000 + year.toInt(), month.toInt())
    }

    fun format(expiry: YearMonth): String =
        "${expiry.monthValue.toString().padStart(2, '0')}/${(expiry.year % 100).toString().padStart(2, '0')}"

    /** A card stays valid through the last day of its expiry month. */
    fun status(expiry: YearMonth, today: LocalDate): ExpiryStatus {
        val daysLeft = ChronoUnit.DAYS.between(today, expiry.atEndOfMonth())
        return when {
            daysLeft < 0 -> ExpiryStatus.EXPIRED
            daysLeft <= SOON_DAYS -> ExpiryStatus.EXPIRES_SOON
            else -> ExpiryStatus.VALID
        }
    }
}
