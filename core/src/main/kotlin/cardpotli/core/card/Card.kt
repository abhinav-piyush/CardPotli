package cardpotli.core.card

import java.security.SecureRandom
import java.time.YearMonth

enum class CardKind { CREDIT, DEBIT }

/**
 * Two colours that run into each other on the front of a card, and two darker ones for its back.
 * White text has a contrast of at least 4.5:1 on all of them. Saved by name, so names are permanent.
 */
enum class CardColour(val front: Pair<Int, Int>, val back: Pair<Int, Int>) {
    GREEN(0x016446 to 0x058560, 0x024831 to 0x003120),
    BLUE(0x3950AE to 0x636EC0, 0x293A82 to 0x192662),
    AMBER(0x914002 to 0xB05F2A, 0x6C2E01 to 0x4D1E00),
    PLUM(0x72487E to 0x906698, 0x54345D to 0x3C2244),
    TEAL(0x01616C to 0x01818E, 0x02464E to 0x002F35),
    WINE(0x8F2F50 to 0xB95275, 0x692039 to 0x4D0F26),
    NAVY(0x214071 to 0x4D6FA8, 0x14294C to 0x051632),
    COCOA(0x6D4938 to 0x936C57, 0x4D3428 to 0x352117),
    SLATE(0x4B5A64 to 0x68777E, 0x354149 to 0x232D33),
    INK(0x212633 to 0x4A5060, 0x0F1118 to 0x020306),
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
