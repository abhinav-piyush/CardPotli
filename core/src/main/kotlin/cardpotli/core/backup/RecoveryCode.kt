package cardpotli.core.backup

import java.security.MessageDigest
import java.security.SecureRandom

sealed interface ParsedCode {
    class Valid(val code: RecoveryCode) : ParsedCode
    enum class Invalid : ParsedCode { WRONG_LENGTH, UNKNOWN_CHARACTER, TYPING_MISTAKE }
}

/**
 * The secret that opens a backup: 130 random bits as 26 Crockford Base32 characters, plus two
 * check characters that catch typing mistakes. The app always creates it. Users never choose it,
 * because codes that people invent can be guessed offline.
 */
class RecoveryCode private constructor(private val characters: ByteArray) {
    /** The 26 characters as ASCII, without check characters. The caller must wipe the copy. */
    internal fun secret(): ByteArray = characters.copyOf()

    /** Seven groups of four, for showing to the user. */
    fun display(): String =
        (characters + checkCharacters(characters)).decodeToString().chunked(4).joinToString("-")

    fun sameAs(other: RecoveryCode): Boolean = MessageDigest.isEqual(characters, other.characters)

    /** Never prints the code, so it cannot reach a log by accident. */
    override fun toString(): String = "RecoveryCode(hidden)"

    companion object {
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val SECRET_LENGTH = 26
        private const val FULL_LENGTH = 28
        private val checkLabel = "cardpotli/recovery-code/v1\u0000".encodeToByteArray()

        fun generate(random: SecureRandom = SecureRandom()): RecoveryCode {
            val characters = ByteArray(SECRET_LENGTH).also(random::nextBytes)
            // 256 is a multiple of 32, so taking the low five bits keeps every character equally likely.
            for (index in characters.indices) {
                characters[index] = ALPHABET[characters[index].toInt() and 31].code.toByte()
            }
            return RecoveryCode(characters)
        }

        /** Ignores letter case, spaces and dashes. Reads I and L as 1, and O as 0. */
        fun parse(input: CharSequence): ParsedCode {
            val typed = ByteArray(FULL_LENGTH)
            var count = 0
            for (char in input) {
                if (char.isWhitespace() || char == '-' || char in '\u2010'..'\u2015') continue
                val character = normalized(char) ?: return ParsedCode.Invalid.UNKNOWN_CHARACTER
                if (count == FULL_LENGTH) return ParsedCode.Invalid.WRONG_LENGTH
                typed[count++] = character.code.toByte()
            }
            if (count != FULL_LENGTH) return ParsedCode.Invalid.WRONG_LENGTH
            val characters = typed.copyOf(SECRET_LENGTH)
            val check = typed.copyOfRange(SECRET_LENGTH, FULL_LENGTH)
            if (!check.contentEquals(checkCharacters(characters))) return ParsedCode.Invalid.TYPING_MISTAKE
            return ParsedCode.Valid(RecoveryCode(characters))
        }

        private fun normalized(char: Char): Char? =
            when (val upper = if (char in 'a'..'z') char - 32 else char) {
                'I', 'L' -> '1'
                'O' -> '0'
                in ALPHABET -> upper
                else -> null
            }

        /** The first ten bits of a SHA-256 hash, as two characters. */
        private fun checkCharacters(characters: ByteArray): ByteArray {
            val hash = MessageDigest.getInstance("SHA-256").digest(checkLabel + characters)
            val bits = ((hash[0].toInt() and 0xFF) shl 2) or ((hash[1].toInt() and 0xFF) shr 6)
            return byteArrayOf(ALPHABET[bits shr 5].code.toByte(), ALPHABET[bits and 31].code.toByte())
        }
    }
}
