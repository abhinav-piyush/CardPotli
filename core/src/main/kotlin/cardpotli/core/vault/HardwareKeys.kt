package cardpotli.core.vault

/**
 * Secret keys that live in the phone's security chip and cannot be copied out of it. Each PIN or
 * password slot has its own key.
 */
interface HardwareKeys {
    @Throws(HardwareKeyException::class)
    fun create(name: String)

    /** HMAC-SHA256 of [input], calculated inside the chip. */
    @Throws(HardwareKeyException::class)
    fun hmac(name: String, input: ByteArray): ByteArray
}

/**
 * The chip did not answer. This is never the same as a wrong PIN.
 *
 * @property lost true if the key is gone for good, so only the recovery code can open the vault
 */
class HardwareKeyException(val lost: Boolean, cause: Throwable? = null) : Exception(cause)
