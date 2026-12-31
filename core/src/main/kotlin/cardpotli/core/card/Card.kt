package cardpotli.core.card

import java.security.SecureRandom
import java.time.YearMonth

enum class CardKind { CREDIT, DEBIT }

/**
 * The colour of a card's front, and a darker one for its back. White text has a contrast of at least 4.5:1 on all of
 * them. The app draws its own picture for each. Saved by name, so names are permanent.
 */
enum class CardColour(val front: Int, val back: Int) {
    GREEN(0x026E4E, 0x02563D),
    BLUE(0x4659B3, 0x37478F),
    AMBER(0x9A490E, 0x79390A),
    PLUM(0x7B5186, 0x61406A),
    TEAL(0x016B77, 0x01545E),
    WINE(0x9D3A5C, 0x7C2E49),
    NAVY(0x2F4E82, 0x243D66),
    COCOA(0x795441, 0x604233),
    SLATE(0x54636C, 0x414D54),
    INK(0x29282C, 0x1B1A1D),
}

object CardLimits {
    const val CARDS = 500
    const val TEXT = 200
    const val NOTES = 4_000
    const val CATEGORY = 24
    const val OWN_CATEGORIES = 50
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
    val category: String = CardCategories.OTHER,
    /** Its own lock, or null if it opens with all the others. */
    val lock: CardLock? = null,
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

/** A card as the vault and backups keep it. */
sealed interface StoredCard {
    val card: Card
}

class CardEntry(override val card: Card, val secrets: CardSecrets) : StoredCard {
    override fun toString() = "CardEntry(hidden)"
}

class LockedEntry(override val card: Card, val locked: LockedSecrets) : StoredCard {
    override fun toString() = "LockedEntry(hidden)"
}
