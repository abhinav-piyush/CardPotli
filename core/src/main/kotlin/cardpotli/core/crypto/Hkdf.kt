package cardpotli.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HKDF-SHA256 from RFC 5869. */
internal object Hkdf {
    private const val HASH_LENGTH = 32

    fun extract(salt: ByteArray, inputKey: ByteArray): ByteArray =
        // The RFC replaces a missing salt with zeros. Java also rejects empty HMAC keys.
        hmac(if (salt.isEmpty()) ByteArray(HASH_LENGTH) else salt).doFinal(inputKey)

    fun expand(pseudoRandomKey: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..255 * HASH_LENGTH)
        val mac = hmac(pseudoRandomKey)
        val output = ByteArray(length)
        var block = ByteArray(0)
        var filled = 0
        var counter = 1
        while (filled < length) {
            mac.update(block)
            mac.update(info)
            mac.update(counter.toByte())
            block.fill(0)
            block = mac.doFinal()
            val count = minOf(HASH_LENGTH, length - filled)
            block.copyInto(output, filled, 0, count)
            filled += count
            counter++
        }
        block.fill(0)
        return output
    }

    private fun hmac(key: ByteArray): Mac =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
}
