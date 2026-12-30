package cardpotli.core.card

import java.text.Normalizer

/**
 * Finds cards by what is visible after the PIN. Every word of the query must appear in the bank,
 * nickname, category, network or last four digits. Capitals and accents don't matter.
 */
class CardSearch(query: String) {
    private val words = query.simplified().split(' ', '\n', '\t').filter(String::isNotEmpty)

    fun matches(card: Card): Boolean {
        val texts = buildList {
            add(card.bank)
            add(card.nickname)
            add(card.category)
            add(card.lastFour)
            if (card.network != CardNetwork.UNKNOWN) {
                add(card.network.displayName)
                add(card.network.name) // "Amex" is not part of "American Express".
            }
        }.map { it.simplified() }
        return words.all { word -> texts.any { word in it } }
    }

    private companion object {
        // Only Latin accents. In Indian scripts the other marks are vowels.
        val accents = Regex("\\p{InCombiningDiacriticalMarks}+")

        fun String.simplified() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").lowercase()
    }
}
