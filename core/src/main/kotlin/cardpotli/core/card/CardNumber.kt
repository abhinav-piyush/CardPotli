package cardpotli.core.card

/** Rules for card numbers. "Digits" always means ASCII 0 to 9 with no separators. */
object CardNumber {
    const val MIN_LENGTH = 12
    const val MAX_LENGTH = 19

    /** Removes spaces and dashes. Returns null if anything else is not a digit. */
    fun digitsOrNull(input: CharSequence): String? {
        val digits = StringBuilder(input.length)
        for (char in input) {
            when {
                char in '0'..'9' -> digits.append(char)
                char == '-' || char.isWhitespace() -> Unit
                else -> return null
            }
        }
        return digits.toString()
    }

    /** Catches typing mistakes. It does not prove that a card exists. */
    fun passesLuhn(digits: CharSequence): Boolean {
        if (digits.isEmpty()) return false
        var sum = 0
        for (index in digits.indices) {
            val char = digits[digits.length - 1 - index]
            if (char !in '0'..'9') return false
            var value = char - '0'
            if (index % 2 == 1) {
                value *= 2
                if (value > 9) value -= 9
            }
            sum += value
        }
        return sum % 10 == 0
    }

    /** Adds spaces for display: 4-6-4 for 14 digits, 4-6-5 for 15, otherwise groups of four. */
    fun grouped(digits: CharSequence): String {
        val breaks = when (digits.length) {
            14, 15 -> setOf(4, 10)
            else -> (4 until digits.length step 4).toSet()
        }
        return buildString {
            digits.forEachIndexed { index, char ->
                if (index in breaks) append(' ')
                append(char)
            }
        }
    }

    fun lastFour(digits: CharSequence): String = digits.takeLast(4).toString()
}
