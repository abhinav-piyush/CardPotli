package cardpotli.core.backup

import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.Argon2id
import cardpotli.core.crypto.Hkdf
import cardpotli.core.crypto.PasswordHash
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

sealed interface BackupResult {
    class Opened(val payload: ByteArray) : BackupResult

    enum class Failed : BackupResult {
        NOT_A_BACKUP,
        NEWER_VERSION,
        DAMAGED,

        /** The code belongs to another backup. Damage to the file's header looks the same. */
        WRONG_CODE,
        NOT_ENOUGH_MEMORY,
    }
}

/**
 * Backup file format, version 1. The layout is in docs/research/01-encryption.md, section 8.1.
 * Any change to the bytes needs a new version, and this version must stay readable for ever.
 */
object BackupFile {
    private const val MAJOR_VERSION = 1
    private const val MINOR_VERSION = 0
    private const val HEADER_LENGTH = 104
    private const val COMMITMENT_OFFSET = 72
    private const val SALT_LENGTH = 32
    private const val NONCE_LENGTH = 12
    private const val KEY_LENGTH = 32
    private const val TAG_LENGTH = 16
    private const val PADDING_BLOCK = 4096
    private const val LENGTH_FIELD = 4
    private const val HASH_ARGON2ID = 1
    private const val SUITE_AES_GCM_COMMITTED = 1
    private const val SECRET_RECOVERY_CODE = 1

    private const val MIN_ENCRYPTED = PADDING_BLOCK + TAG_LENGTH
    private const val MAX_ENCRYPTED = 4 * 1024 * 1024
    private const val MAX_PADDED = (MAX_ENCRYPTED - TAG_LENGTH) / PADDING_BLOCK * PADDING_BLOCK
    const val MAX_PAYLOAD_LENGTH = MAX_PADDED - LENGTH_FIELD

    /** Callers should stop reading a chosen file once it is longer than this. */
    const val MAX_FILE_LENGTH = HEADER_LENGTH + MAX_ENCRYPTED

    private val magic = "CRDPOTLI".encodeToByteArray()
    private val encryptionLabel = "cardpotli/backup/v1/enc\u0000".encodeToByteArray()
    private val commitmentLabel = "cardpotli/backup/v1/commit\u0000".encodeToByteArray()

    fun create(payload: ByteArray, code: RecoveryCode): ByteArray {
        val random = SecureRandom()
        return create(
            payload, code,
            salt = ByteArray(SALT_LENGTH).also(random::nextBytes),
            nonce = ByteArray(NONCE_LENGTH).also(random::nextBytes),
            passwordHash = Argon2id,
        )
    }

    fun open(file: ByteArray, code: RecoveryCode): BackupResult = open(file, code, Argon2id)

    /** Tests pass a fixed salt and nonce. The app must never reuse them. */
    internal fun create(
        payload: ByteArray,
        code: RecoveryCode,
        salt: ByteArray,
        nonce: ByteArray,
        passwordHash: PasswordHash,
    ): ByteArray {
        require(payload.size <= MAX_PAYLOAD_LENGTH) { "Backup is too large" }
        require(salt.size == SALT_LENGTH && nonce.size == NONCE_LENGTH)
        val settings = Argon2Settings.STANDARD
        val padded = pad(payload)
        val file = ByteBuffer.allocate(HEADER_LENGTH + padded.size + TAG_LENGTH)
            .put(magic)
            .put(MAJOR_VERSION.toByte())
            .put(MINOR_VERSION.toByte())
            .putShort(HEADER_LENGTH.toShort())
            .put(HASH_ARGON2ID.toByte())
            .put(SUITE_AES_GCM_COMMITTED.toByte())
            .put(SECRET_RECOVERY_CODE.toByte())
            .put(settings.lanes.toByte())
            .putInt(settings.memoryKib)
            .putInt(settings.passes)
            .put(salt)
            .put(nonce)
            .putInt(padded.size + TAG_LENGTH)
            .array()
        val keys = deriveKeys(file, code, salt, settings, passwordHash)
        try {
            keys.commitment.copyInto(file, COMMITMENT_OFFSET)
            cipher(Cipher.ENCRYPT_MODE, keys.encryption, nonce, file)
                .doFinal(padded, 0, padded.size, file, HEADER_LENGTH)
        } finally {
            keys.wipe()
            padded.fill(0)
        }
        return file
    }

    internal fun open(file: ByteArray, code: RecoveryCode, passwordHash: PasswordHash): BackupResult {
        if (file.size < magic.size + 2 || !file.copyOf(magic.size).contentEquals(magic)) {
            return BackupResult.Failed.NOT_A_BACKUP
        }
        val major = file[8].toInt() and 0xFF
        if (major > MAJOR_VERSION) return BackupResult.Failed.NEWER_VERSION
        if (major != MAJOR_VERSION || file.size !in HEADER_LENGTH + MIN_ENCRYPTED..MAX_FILE_LENGTH) {
            return BackupResult.Failed.DAMAGED
        }

        // Every limit is checked before the password hash runs, so that a hostile file cannot
        // ask for a huge amount of memory or time.
        val header = ByteBuffer.wrap(file, 0, HEADER_LENGTH)
        val minor = header.get(9).toInt() and 0xFF
        val methods = listOf(header.get(12), header.get(13), header.get(14)).map(Byte::toInt)
        if (methods != listOf(HASH_ARGON2ID, SUITE_AES_GCM_COMMITTED, SECRET_RECOVERY_CODE)) {
            return if (minor > MINOR_VERSION) BackupResult.Failed.NEWER_VERSION else BackupResult.Failed.DAMAGED
        }
        val settings = Argon2Settings(
            memoryKib = header.getInt(16),
            passes = header.getInt(20),
            lanes = header.get(15).toInt() and 0xFF,
        )
        val encryptedLength = header.getInt(68)
        val withinLimits = header.getShort(10).toInt() == HEADER_LENGTH &&
            settings.memoryKib in 65_536..262_144 &&
            settings.passes in 3..16 &&
            settings.lanes in 1..8 &&
            encryptedLength == file.size - HEADER_LENGTH
        if (!withinLimits) return BackupResult.Failed.DAMAGED

        val salt = file.copyOfRange(24, 24 + SALT_LENGTH)
        val nonce = file.copyOfRange(56, 56 + NONCE_LENGTH)
        val keys = try {
            deriveKeys(file, code, salt, settings, passwordHash)
        } catch (_: OutOfMemoryError) {
            return BackupResult.Failed.NOT_ENOUGH_MEMORY
        }
        try {
            val commitment = file.copyOfRange(COMMITMENT_OFFSET, HEADER_LENGTH)
            if (!MessageDigest.isEqual(commitment, keys.commitment)) return BackupResult.Failed.WRONG_CODE
            val padded = try {
                cipher(Cipher.DECRYPT_MODE, keys.encryption, nonce, file)
                    .doFinal(file, HEADER_LENGTH, encryptedLength)
            } catch (_: GeneralSecurityException) {
                return BackupResult.Failed.DAMAGED
            }
            val payload = unpad(padded)
            padded.fill(0)
            return if (payload == null) BackupResult.Failed.DAMAGED else BackupResult.Opened(payload)
        } finally {
            keys.wipe()
        }
    }

    private class Keys(val encryption: ByteArray, val commitment: ByteArray) {
        fun wipe() {
            encryption.fill(0)
            commitment.fill(0)
        }
    }

    /** Both keys depend on every header byte before the commitment. */
    private fun deriveKeys(
        file: ByteArray,
        code: RecoveryCode,
        salt: ByteArray,
        settings: Argon2Settings,
        passwordHash: PasswordHash,
    ): Keys {
        val context = file.copyOf(COMMITMENT_OFFSET)
        val secret = code.secret()
        val master = try {
            passwordHash.derive(secret, salt, settings)
        } finally {
            secret.fill(0)
        }
        val pseudoRandomKey = Hkdf.extract(salt, master)
        master.fill(0)
        return Keys(
            encryption = Hkdf.expand(pseudoRandomKey, encryptionLabel + context, KEY_LENGTH),
            commitment = Hkdf.expand(pseudoRandomKey, commitmentLabel + context, KEY_LENGTH),
        ).also { pseudoRandomKey.fill(0) }
    }

    /** The whole header, including the commitment, is authenticated along with the data. */
    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, file: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_LENGTH * 8, nonce))
            updateAAD(file, 0, HEADER_LENGTH)
        }

    /** Adds a length and fills up to a multiple of 4 KiB, which hides how many cards are saved. */
    private fun pad(payload: ByteArray): ByteArray {
        val blocks = (LENGTH_FIELD + payload.size + PADDING_BLOCK - 1) / PADDING_BLOCK
        return ByteBuffer.allocate(blocks * PADDING_BLOCK).putInt(payload.size).put(payload).array()
    }

    private fun unpad(padded: ByteArray): ByteArray? {
        if (padded.isEmpty() || padded.size % PADDING_BLOCK != 0) return null
        val length = ByteBuffer.wrap(padded).getInt()
        if (length !in 0..padded.size - LENGTH_FIELD) return null
        val end = LENGTH_FIELD + length
        if ((end until padded.size).any { padded[it] != 0.toByte() }) return null
        return padded.copyOfRange(LENGTH_FIELD, end)
    }
}
