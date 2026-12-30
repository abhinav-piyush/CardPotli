package cardpotli.core.vault

/** Any digits are accepted. The app does not judge the user's choice (D031). */
object PinRules {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 12
}

/** Rules for the optional second password. */
object PasswordRules {
    const val MIN_LENGTH = 6

    fun isAccepted(password: CharSequence): Boolean =
        password.length in MIN_LENGTH..64 && password.any(Char::isLetter) && password.any(Char::isDigit)
}
