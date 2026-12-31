package cardpotli.core.card

import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.Argon2id
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.crypto.SealedBox
import cardpotli.core.crypto.SealedBox.Purpose
import java.nio.ByteBuffer
import java.security.SecureRandom

/** The own lock of a card: what the user types to open it. Saved by name, so names are permanent. */
enum class CardLock { PIN, PASSWORD }

/**
 * The key of one locked card, made from its own PIN or password. It is kept only while the card is open,
 * so that changes can be saved without asking again.
 *
 * No hardware key takes part, because a locked card must still open after a restore on another phone.
 */
class CardKey internal constructor(internal val header: ByteArray, private val key: ByteArray) {
    val lock: CardLock get() = CardLock.entries[header[0].toInt()]

    internal fun seal(secrets: CardSecrets): LockedSecrets {
        check(key.any { it != 0.toByte() }) { "The key was wiped" }
        val plaintext = CardJson.write(secrets).toString().encodeToByteArray()
        return LockedSecrets(header + SealedBox.seal(key, Purpose.CARD, header, plaintext)).also { plaintext.fill(0) }
    }

    /** The key cannot be used afterwards. */
    fun wipe() = key.fill(0)

    override fun toString() = "CardKey(hidden)"

    companion object {
        /** Slow on purpose. The caller must wipe [secret]. */
        fun create(lock: CardLock, secret: ByteArray): CardKey = create(lock, secret, Argon2id)

        internal fun create(lock: CardLock, secret: ByteArray, hash: PasswordHash): CardKey {
            require(secret.isNotEmpty())
            val settings = Argon2Settings.STANDARD
            val header = ByteBuffer.allocate(LockedSecrets.HEADER)
                .put(lock.ordinal.toByte())
                .put(settings.lanes.toByte())
                .putShort(0)
                .putInt(settings.memoryKib)
                .putInt(settings.passes)
                .put(ByteArray(LockedSecrets.SALT).also(SecureRandom()::nextBytes))
                .array()
            return CardKey(header, stretch(header, secret, hash))
        }

        internal fun stretch(header: ByteArray, secret: ByteArray, hash: PasswordHash): ByteArray {
            val fields = ByteBuffer.wrap(header)
            val settings = Argon2Settings(memoryKib = fields.getInt(4), passes = fields.getInt(8), lanes = header[1].toInt())
            return hash.derive(secret, header.copyOfRange(LockedSecrets.HEADER - LockedSecrets.SALT, LockedSecrets.HEADER), settings)
        }
    }
}

/** The secrets of an opened card, with the key that locks it again. */
class OpenedCard(val secrets: CardSecrets, val key: CardKey) {
    override fun toString() = "OpenedCard(hidden)"
}

/**
 * The secrets of a card with its own lock. Neither the app's PIN nor the recovery code opens them.
 *
 * Layout: lock (1), Argon2 lanes (1), zero (2), memory in KiB (4), passes (4), salt (32), box.
 */
class LockedSecrets internal constructor(internal val bytes: ByteArray) {
    private val header get() = bytes.copyOf(HEADER)
    val lock: CardLock get() = CardLock.entries[bytes[0].toInt()]

    /** Returns null if [secret] is wrong. */
    internal fun open(secret: ByteArray, hash: PasswordHash): OpenedCard? {
        val header = header
        val key = CardKey.stretch(header, secret, hash)
        val plaintext = SealedBox.open(key, Purpose.CARD, header, bytes.copyOfRange(HEADER, bytes.size)) ?: return null
        val secrets = checkNotNull(CardJson.readOrNull(plaintext, CardJson::readSecrets))
        plaintext.fill(0)
        return OpenedCard(secrets, CardKey(header, key))
    }

    /** Every new lock has its own salt, so the same one means the same card, even if it was edited since. */
    fun hasSameLockAs(other: LockedSecrets) = header.contentEquals(other.header)

    override fun toString() = "LockedSecrets(hidden)"

    internal companion object {
        const val SALT = 32
        const val HEADER = 12 + SALT
        private const val MAX_LENGTH = 64 * 1024

        /** Checks everything that can be checked without the secret. The limits keep a hostile file from using up the phone's memory. */
        fun ofOrNull(bytes: ByteArray): LockedSecrets? {
            if (bytes.size !in HEADER + SealedBox.OVERHEAD..MAX_LENGTH) return null
            val fields = ByteBuffer.wrap(bytes)
            val isValid = bytes[0].toInt() in CardLock.entries.indices && bytes[1].toInt() in 1..8 && fields.getShort(2) == 0.toShort() &&
                fields.getInt(4) in 19_456..262_144 && fields.getInt(8) in 2..16
            return if (isValid) LockedSecrets(bytes) else null
        }
    }
}
