package cardpotli.core.backup

import cardpotli.core.backup.BackupResult.Failed.DAMAGED
import cardpotli.core.backup.BackupResult.Failed.NEWER_VERSION
import cardpotli.core.backup.BackupResult.Failed.NOT_A_BACKUP
import cardpotli.core.backup.BackupResult.Failed.NOT_ENOUGH_MEMORY
import cardpotli.core.backup.BackupResult.Failed.WRONG_CODE
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.crypto.Argon2id
import cardpotli.core.crypto.Hkdf
import cardpotli.core.crypto.PasswordHash
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** The code of the sample backup. It is public and must never protect real cards. */
internal const val SAMPLE_CODE = "0123-4567-89AB-CDEF-GHJK-MNPQ-RS2D"

class BackupFileTest {
    private val code = assertIs<ParsedCode.Valid>(RecoveryCode.parse(SAMPLE_CODE)).code
    private val salt = ByteArray(32) { it.toByte() }
    private val nonce = ByteArray(12) { (100 + it).toByte() }
    private val payload = "{\"schemaVersion\":1,\"sample\":\"CardPotli \u20B9\"}".encodeToByteArray()

    /** Argon2id is slow on purpose. Tests that open thousands of files use this instead. */
    private val fastHash = PasswordHash { secret, salt, settings ->
        MessageDigest.getInstance("SHA-256").digest(secret + salt + settings.toString().encodeToByteArray())
    }
    private val mustNotRun = PasswordHash { _, _, _ -> error("The password hash ran on a file that breaks the limits") }

    private val small = BackupFile.create(payload, code, salt, nonce, fastHash)

    private fun assertOpens(expected: ByteArray, result: BackupResult) =
        assertContentEquals(expected, assertIs<BackupResult.Opened>(result).payload)

    // Real Argon2id

    @Test
    fun `the sample made by the separate Python program is reproduced byte for byte`() {
        val sample = checkNotNull(javaClass.getResource("/backup-v1.cardpotli")).readBytes()
        assertContentEquals(sample, BackupFile.create(payload, code, salt, nonce, Argon2id))
        assertOpens(payload, BackupFile.open(sample, code))
    }

    @Test
    fun `a new backup opens with its own code and no other`() {
        val file = BackupFile.create(payload, code)
        assertOpens(payload, BackupFile.open(file, code))
        assertEquals(WRONG_CODE, BackupFile.open(file, RecoveryCode.generate()))
    }

    @Test
    fun `two backups of the same cards share no secret bytes`() {
        val files = List(2) { BackupFile.create(payload, code) }
        for (part in listOf(24 until 56, 56 until 68, 72 until 104, 104 until 136)) {
            assertFalse(files[0].sliceArray(part).contentEquals(files[1].sliceArray(part)), "bytes $part")
        }
    }

    // Size

    @Test
    fun `every payload size around a block edge survives`() {
        for (size in listOf(0, 1, 4091, 4092, 4093, 8188, 8189, BackupFile.MAX_PAYLOAD_LENGTH)) {
            val data = ByteArray(size) { (it * 31).toByte() }
            val file = BackupFile.create(data, code, salt, nonce, fastHash)
            assertEquals(0, (file.size - 104 - 16) % 4096)
            assertOpens(data, BackupFile.open(file, code, fastHash))
        }
    }

    @Test
    fun `a payload over the limit is refused`() {
        assertFailsWith<IllegalArgumentException> {
            BackupFile.create(ByteArray(BackupFile.MAX_PAYLOAD_LENGTH + 1), code, salt, nonce, mustNotRun)
        }
    }

    // Damage and hostile files

    @Test
    fun `changing any single bit is caught`() {
        for (index in small.indices) {
            for (bit in 0..7) {
                val changed = small.copyOf().also { it[index] = (it[index].toInt() xor (1 shl bit)).toByte() }
                val expected = when (index) {
                    in 0..7 -> setOf(NOT_A_BACKUP)
                    8 -> setOf(NEWER_VERSION, DAMAGED)
                    in 15..23 -> setOf(DAMAGED, WRONG_CODE)
                    9, in 24..67, in 72..103 -> setOf(WRONG_CODE)
                    else -> setOf(DAMAGED)
                }
                assertContains(expected, BackupFile.open(changed, code, fastHash), "byte $index, bit $bit")
            }
        }
    }

    @Test
    fun `a file cut at any length is refused before the password hash`() {
        for (length in small.indices) {
            val expected = if (length < 10) NOT_A_BACKUP else DAMAGED
            assertEquals(expected, BackupFile.open(small.copyOf(length), code, mustNotRun), "length $length")
        }
    }

    @Test
    fun `extra bytes at the end are refused before the password hash`() {
        for (extra in listOf(1, 16, 4096, BackupFile.MAX_FILE_LENGTH)) {
            assertEquals(DAMAGED, BackupFile.open(small.copyOf(small.size + extra), code, mustNotRun))
        }
    }

    @Test
    fun `settings outside the limits are refused before the password hash`() {
        val memory = listOf(0, 1, 65_535, 262_145, Int.MAX_VALUE, -1, Int.MIN_VALUE).map { small.withInt(16, it) }
        val passes = listOf(0, 1, 2, 17, Int.MAX_VALUE, -1, Int.MIN_VALUE).map { small.withInt(20, it) }
        val lanes = listOf(0, 9, 127, 128, 255).map { small.withByte(15, it) }
        val lengths = listOf(0, 4111, 4113, Int.MAX_VALUE, -1).map { small.withInt(68, it) }
        for (file in memory + passes + lanes + lengths) {
            assertEquals(DAMAGED, BackupFile.open(file, code, mustNotRun))
        }
    }

    @Test
    fun `settings at the limits are accepted`() {
        for ((memory, passes, lanes) in listOf(Triple(65_536, 3, 1), Triple(262_144, 16, 8))) {
            val file = build(memory = memory, passes = passes, lanes = lanes)
            assertOpens(payload, BackupFile.open(file, code, fastHash))
        }
    }

    @Test
    fun `newer files are named as newer only when they really are`() {
        assertOpens(payload, BackupFile.open(build(minor = 7), code, fastHash))
        assertEquals(NEWER_VERSION, BackupFile.open(small.withByte(8, 2), code, mustNotRun))
        assertEquals(NEWER_VERSION, BackupFile.open(small.withByte(8, 255), code, mustNotRun))
        assertEquals(NEWER_VERSION, BackupFile.open(small.withByte(9, 1).withByte(13, 2), code, mustNotRun))
        assertEquals(DAMAGED, BackupFile.open(small.withByte(13, 2), code, mustNotRun))
        assertEquals(DAMAGED, BackupFile.open(small.withByte(8, 0), code, mustNotRun))
    }

    @Test
    fun `wrong padding is refused even when the code is right`() {
        val block = ByteBuffer.allocate(4096).putInt(payload.size).put(payload).array()
        val broken = mapOf(
            "stray byte at the end" to block.withByte(4095, 1),
            "stray byte after the data" to block.withByte(4 + payload.size, 1),
            "length one too long" to ByteArray(4096).withInt(0, 4093),
            "huge length" to block.withInt(0, Int.MAX_VALUE),
            "negative length" to block.withInt(0, -1),
            "most negative length" to block.withInt(0, Int.MIN_VALUE),
            "not a whole block" to block + ByteArray(1),
        )
        assertOpens(payload, BackupFile.open(build(padded = block), code, fastHash))
        for ((name, padded) in broken) {
            assertEquals(DAMAGED, BackupFile.open(build(padded = padded), code, fastHash), name)
        }
    }

    @Test
    fun `running out of memory is reported and does not crash`() {
        val result = BackupFile.open(small, code) { _, _, _ -> throw OutOfMemoryError("test") }
        assertEquals(NOT_ENOUGH_MEMORY, result)
    }

    /** Writes files that the app itself would never write. */
    private fun build(
        minor: Int = 0,
        memory: Int = 65_536,
        passes: Int = 3,
        lanes: Int = 4,
        padded: ByteArray = ByteBuffer.allocate(4096).putInt(payload.size).put(payload).array(),
    ): ByteArray {
        val header = small.copyOf(104).withByte(9, minor).withByte(15, lanes)
            .withInt(16, memory).withInt(20, passes).withInt(68, padded.size + 16)
        val settings = Argon2Settings(memory, passes, lanes)
        val key = Hkdf.extract(salt, fastHash.derive(code.secret(), salt, settings))
        fun expand(label: String) = Hkdf.expand(key, "$label\u0000".encodeToByteArray() + header.copyOf(72), 32)
        expand("cardpotli/backup/v1/commit").copyInto(header, 72)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(expand("cardpotli/backup/v1/enc"), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(header)
        return header + cipher.doFinal(padded)
    }

    private fun ByteArray.withByte(at: Int, value: Int) = copyOf().also { it[at] = value.toByte() }
    private fun ByteArray.withInt(at: Int, value: Int) = copyOf().also { ByteBuffer.wrap(it).putInt(at, value) }
}
