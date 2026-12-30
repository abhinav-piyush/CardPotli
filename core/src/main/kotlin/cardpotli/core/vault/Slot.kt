package cardpotli.core.vault

import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.PasswordHash
import cardpotli.core.crypto.SealedBox
import cardpotli.core.crypto.SealedBox.Purpose
import java.nio.ByteBuffer
import java.security.SecureRandom

internal enum class SlotType(val usesHardware: Boolean) {
    PIN(true),
    SECOND_PASSWORD(true),
    RECOVERY_CODE(false),
}

/** The two data keys. One is missing when a secret does not open that part of the vault. */
internal class DataKeys(val index: ByteArray?, val records: ByteArray?) {
    @Volatile
    var isWiped = false
        private set

    fun wipe() {
        isWiped = true
        index?.fill(0)
        records?.fill(0)
    }

    companion object {
        const val KEY_LENGTH = 32

        fun random(): DataKeys {
            val random = SecureRandom()
            return DataKeys(ByteArray(KEY_LENGTH).also(random::nextBytes), ByteArray(KEY_LENGTH).also(random::nextBytes))
        }
    }
}

/**
 * One way to open the vault. It holds the data keys, locked with a PIN, a password or the recovery
 * code. For PINs and passwords the hardware key takes part in every guess, so guessing cannot be
 * moved to a faster computer.
 */
internal class Slot(private val header: ByteArray, private val box: ByteArray) {
    val type: SlotType = SlotType.entries[header[0].toInt()]
    val hardwareKeyName: String? = if (type.usesHardware) hardwareKeyName(header) else null

    /** Returns null if the secret is wrong. */
    fun open(secret: ByteArray, hardware: HardwareKeys, passwordHash: PasswordHash): DataKeys? {
        val key = stretch(header, secret, hardware, passwordHash)
        val keys = SealedBox.open(key, Purpose.SLOT, header, box)
        key.fill(0)
        if (keys == null) return null
        val index = if (header.holds(INDEX_KEY)) keys.copyOf(DataKeys.KEY_LENGTH) else null
        val records = if (header.holds(RECORDS_KEY)) keys.copyOfRange(keys.size - DataKeys.KEY_LENGTH, keys.size) else null
        keys.fill(0)
        return DataKeys(index, records)
    }

    fun encode(): ByteArray = header + box

    companion object {
        private const val INDEX_KEY = 1
        private const val RECORDS_KEY = 2
        private const val SALT_OFFSET = 16
        private const val HEADER_LENGTH = 48
        private const val KEY_NAME_BYTES = 16

        /** The hardware key is created here. Keys of replaced slots must be deleted by the caller. */
        fun create(
            type: SlotType,
            secret: ByteArray,
            keys: DataKeys,
            settings: Argon2Settings,
            hardware: HardwareKeys,
            passwordHash: PasswordHash,
        ): Slot {
            val held = (if (keys.index != null) INDEX_KEY else 0) or (if (keys.records != null) RECORDS_KEY else 0)
            val header = ByteBuffer.allocate(HEADER_LENGTH)
                .put(type.ordinal.toByte())
                .put(held.toByte())
                .put(settings.lanes.toByte())
                .put(0)
                .putInt(settings.memoryKib)
                .putInt(settings.passes)
                .putInt(settings.outputLength)
                .put(ByteArray(HEADER_LENGTH - SALT_OFFSET).also(SecureRandom()::nextBytes))
                .array()
            if (type.usesHardware) hardware.create(hardwareKeyName(header))
            val key = stretch(header, secret, hardware, passwordHash)
            val plaintext = (keys.index ?: ByteArray(0)) + (keys.records ?: ByteArray(0))
            val box = SealedBox.seal(key, Purpose.SLOT, header, plaintext)
            key.fill(0)
            plaintext.fill(0)
            return Slot(header, box)
        }

        /** Throws [IllegalArgumentException] if anything is outside the limits. */
        fun decode(source: ByteBuffer): Slot {
            val header = ByteArray(HEADER_LENGTH).also(source::get)
            val settings = settings(header)
            val held = header[1].toInt()
            require(header[0].toInt() in SlotType.entries.indices && held in 1..3 && header[3].toInt() == 0)
            require(settings.memoryKib in 19_456..262_144)
            require(settings.passes in 2..16)
            require(settings.lanes in 1..8)
            require(settings.outputLength in DataKeys.KEY_LENGTH..262_144)
            val box = ByteArray(SealedBox.OVERHEAD + DataKeys.KEY_LENGTH * Integer.bitCount(held)).also(source::get)
            return Slot(header, box)
        }

        private fun stretch(header: ByteArray, secret: ByteArray, hardware: HardwareKeys, passwordHash: PasswordHash): ByteArray {
            val salt = header.copyOfRange(SALT_OFFSET, HEADER_LENGTH)
            val stretched = passwordHash.derive(secret, salt, settings(header))
            if (!SlotType.entries[header[0].toInt()].usesHardware) return stretched
            // The stretched PIN is mixed in twice, so a faulty chip cannot remove it from the result.
            val key = hardware.hmac(hardwareKeyName(header), stretched) + stretched.copyOf(DataKeys.KEY_LENGTH)
            stretched.fill(0)
            return key
        }

        private fun settings(header: ByteArray): Argon2Settings {
            val fields = ByteBuffer.wrap(header)
            return Argon2Settings(
                memoryKib = fields.getInt(4),
                passes = fields.getInt(8),
                lanes = header[2].toInt() and 0xFF,
                outputLength = fields.getInt(12),
            )
        }

        private fun hardwareKeyName(header: ByteArray): String =
            "vault-" + header.copyOfRange(SALT_OFFSET, SALT_OFFSET + KEY_NAME_BYTES).toHexString()

        private fun ByteArray.holds(key: Int) = this[1].toInt() and key != 0
    }
}
