package cardpotli.core.vault

import java.nio.CharBuffer
import java.text.Normalizer

/** Any digits are accepted. The app does not judge the user's choice (D031). */
object PinRules {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 12
}

/** Rules for the optional second password. */
object PasswordRules {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 64

    fun isAccepted(password: CharSequence): Boolean = normalized(password).let {
        it.length in MIN_LENGTH..MAX_LENGTH && it.any(Char::isLetter) && it.any(Char::isDigit)
    }

    /** The bytes that protect the vault. The caller must wipe them. */
    fun toBytes(password: CharSequence): ByteArray {
        val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(normalized(password)))
        return ByteArray(encoded.remaining()).also(encoded::get).also { encoded.array().fill(0) }
    }

    /** Keyboards write letters such as é as one character or as two. Both must open the same vault. */
    private fun normalized(password: CharSequence): CharSequence =
        if (Normalizer.isNormalized(password, Normalizer.Form.NFC)) password else Normalizer.normalize(password, Normalizer.Form.NFC)
}
