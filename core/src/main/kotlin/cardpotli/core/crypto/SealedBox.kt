package cardpotli.core.crypto

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts one piece of the vault: salt (32), nonce (12), commitment (32), then AES-256-GCM output.
 *
 * Every call uses a new random salt, so every box has its own key. The purpose and the context are
 * part of that key: a box moved to another place in the file, or to another file, does not open.
 */
internal object SealedBox {
    private const val SALT = 32
    private const val NONCE = 12
    private const val COMMITMENT = 32
    private const val HEADER = SALT + NONCE + COMMITMENT
    private const val TAG = 16
    const val OVERHEAD = HEADER + TAG

    enum class Purpose(val label: String) { SLOT("slot"), RECORD("record"), INDEX("index"), CARD("card") }

    fun seal(key: ByteArray, purpose: Purpose, context: ByteArray, plaintext: ByteArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val (encryption, commitment) = deriveKeys(key, salt, purpose, context)
        val header = salt + nonce + commitment
        return header + cipher(Cipher.ENCRYPT_MODE, encryption, nonce, header).doFinal(plaintext)
    }

    /** Returns null if the key or context is wrong, or if any byte was changed. */
    fun open(key: ByteArray, purpose: Purpose, context: ByteArray, box: ByteArray): ByteArray? {
        if (box.size < OVERHEAD) return null
        val salt = box.copyOf(SALT)
        val nonce = box.copyOfRange(SALT, SALT + NONCE)
        val (encryption, commitment) = deriveKeys(key, salt, purpose, context)
        if (!MessageDigest.isEqual(commitment, box.copyOfRange(SALT + NONCE, HEADER))) return null
        return try {
            cipher(Cipher.DECRYPT_MODE, encryption, nonce, box.copyOf(HEADER)).doFinal(box, HEADER, box.size - HEADER)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun deriveKeys(key: ByteArray, salt: ByteArray, purpose: Purpose, context: ByteArray): Pair<ByteArray, ByteArray> {
        val pseudoRandomKey = Hkdf.extract(salt, key)
        val bound = MessageDigest.getInstance("SHA-256").digest(context)
        fun expand(use: String) =
            Hkdf.expand(pseudoRandomKey, "cardpotli/vault/v1/${purpose.label}/$use\u0000".encodeToByteArray() + bound, 32)
        return Pair(expand("enc"), expand("commit")).also { pseudoRandomKey.fill(0) }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, header: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, nonce))
            updateAAD(header)
            key.fill(0)
        }
}
