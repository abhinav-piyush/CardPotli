package cardpotli.core.card

import java.security.SecureRandom
import java.time.YearMonth

enum class CardKind { CREDIT, DEBIT }

/** White text is readable on every colour. Ratios: docs/research/04-nfc-hardening-ui.md, C4. */
enum class CardColour(val rgb: Int) {
    INK(0x23262F),
    NAVY(0x1F3A5F),
    TEAL(0x0F5B5E),
    FOREST(0x23573A),
    OLIVE(0x5B5A1E),
    CLAY(0x8C3F27),
    WINE(0x7A2440),
    PLUM(0x5B2E6B),
    SLATE(0x4A5568),
    COCOA(0x5C4033),
}

object CardLimits {
    const val CARDS = 500
    const val TEXT = 200
    const val NOTES = 4_000
}

/** The part of a card that is visible after the PIN. Everything else is in [CardSecrets]. */
data class Card(
    val id: String,
    val nickname: String,
    val bank: String,
    val network: CardNetwork,
    val kind: CardKind,
    val colour: CardColour,
    val lastFour: String,
    val pinned: Boolean = false,
) {
    override fun toString() = "Card(hidden)"

    companion object {
        private const val ID_BYTES = 16

        fun newId(): String = ByteArray(ID_BYTES).also(SecureRandom()::nextBytes).toHexString()
    }
}

/** Not a data class, because a generated toString() would print every field. */
class CardSecrets(val number: String, val expiry: YearMonth?, val cvv: String?, val holder: String, val notes: String) {
    override fun toString() = "CardSecrets(hidden)"
}

class CardEntry(val card: Card, val secrets: CardSecrets) {
    override fun toString() = "CardEntry(hidden)"
}
