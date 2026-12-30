package cardpotli.core.card

private class Prefix(private val low: String, private val high: String = low) {
    init {
        require(low.length == high.length && low <= high)
    }

    fun matches(digits: String) =
        digits.length >= low.length && digits.take(low.length) in low..high

    /** True when more typing could still turn [digits] into a match. */
    fun couldMatch(digits: String) =
        digits.length < low.length && digits in low.take(digits.length)..high.take(digits.length)
}

private fun prefixes(vararg ranges: String): List<Prefix> =
    ranges.map { range ->
        val ends = range.split('-')
        Prefix(ends.first(), ends.last())
    }

/**
 * Card networks in the order they are checked. RuPay is first because its ranges overlap with
 * those of Discover and JCB. No official public RuPay list exists, so the result is only a
 * suggestion that the user can change. Sources: docs/research/04-nfc-hardening-ui.md, part D.
 */
enum class CardNetwork(
    val displayName: String,
    val lengths: Set<Int>,
    val cvvLength: Int,
    private val prefixes: List<Prefix>,
) {
    RUPAY(
        "RuPay", setOf(16), 3,
        prefixes(
            "508227", "5085-5089", "603741", "606985-606989", "60699", "6070-6078",
            "60790-60797", "607980-607984", "608001-608009", "60801-60809", "6081-6084",
            "608500", "65215-65219", "6522-6529", "6530", "65310-65314", "817290", "817368",
            "817378", "353800", "82",
        ),
    ),
    AMEX("American Express", setOf(15), 4, prefixes("34", "37")),
    JCB("JCB", (16..19).toSet(), 3, prefixes("3528-3589")),
    DINERS("Diners Club", (14..19).toSet(), 3, prefixes("300-305", "3095", "36", "38", "39")),
    VISA("Visa", setOf(13, 16, 19), 3, prefixes("4")),
    MASTERCARD("Mastercard", setOf(16), 3, prefixes("51-55", "2221-2720")),
    DISCOVER("Discover", (16..19).toSet(), 3, prefixes("6011", "644-658")),
    MAESTRO("Maestro", (12..19).toSet(), 3, prefixes("50", "56-58", "63", "67")),
    UNKNOWN("Unknown", (CardNumber.MIN_LENGTH..CardNumber.MAX_LENGTH).toSet(), 3, emptyList()),
    ;

    companion object {
        /**
         * Works on partly typed numbers. It returns [UNKNOWN] while a network checked earlier is
         * still possible, so a suggestion never changes to another network as the user types.
         */
        fun detect(digits: String): CardNetwork {
            if (digits.isEmpty()) return UNKNOWN
            for (network in entries) {
                if (network.prefixes.any { it.matches(digits) }) return network
                if (network.prefixes.any { it.couldMatch(digits) }) return UNKNOWN
            }
            return UNKNOWN
        }
    }
}
