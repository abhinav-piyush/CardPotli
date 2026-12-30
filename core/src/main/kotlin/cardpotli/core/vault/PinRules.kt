package cardpotli.core.vault

/** Works on ASCII digits in a byte array, so that a PIN never has to become a String. */
object PinRules {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 12

    /** Lines and corners on a phone keypad. */
    private val keypadPatterns =
        listOf("147258", "258369", "147369", "159753", "357159", "789456", "456123", "741852", "852963", "963852", "321654", "654987")

    /** True for the PINs that people pick most, which an attacker would try first. */
    fun isObvious(pin: ByteArray): Boolean {
        val steps = (1 until pin.size).map { (pin[it] - pin[it - 1] + 10) % 10 }
        val isRun = steps.distinct().size == 1
        val fewDigits = pin.distinct().size <= 2
        val isRepeated = (1..pin.size / 2).any { part -> pin.size % part == 0 && pin.indices.all { pin[it] == pin[it % part] } }
        val isPairs = pin.size % 2 == 0 && steps.filterIndexed { index, _ -> index % 2 == 0 }.all { it == 0 }
        val isPattern =
            keypadPatterns.any { pattern -> pin.size == pattern.length && pin.indices.all { pin[it].toInt() == pattern[it].code } }
        return isRun || fewDigits || isRepeated || isPairs || isPattern
    }
}

/** Rules for the optional second password. */
object PasswordRules {
    const val MIN_LENGTH = 6

    fun isAccepted(password: CharSequence): Boolean =
        password.length in MIN_LENGTH..64 && password.any(Char::isLetter) && password.any(Char::isDigit)
}
