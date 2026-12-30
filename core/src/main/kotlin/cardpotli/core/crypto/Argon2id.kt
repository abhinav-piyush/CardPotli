package cardpotli.core.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

data class Argon2Settings(val memoryKib: Int, val passes: Int, val lanes: Int) {
    companion object {
        /** The second recommended option in RFC 9106. */
        val STANDARD = Argon2Settings(memoryKib = 64 * 1024, passes = 3, lanes = 4)
    }
}

/** Turns a secret into a 32-byte key. An interface so that tests can use a fast stand-in. */
internal fun interface PasswordHash {
    fun derive(secret: ByteArray, salt: ByteArray, settings: Argon2Settings): ByteArray
}

/** Argon2id version 1.3. */
internal object Argon2id : PasswordHash {
    private const val KEY_LENGTH = 32

    override fun derive(secret: ByteArray, salt: ByteArray, settings: Argon2Settings): ByteArray =
        derive(secret, salt, settings, pepper = null, associatedData = null)

    /** The last two inputs are used only by the RFC 9106 test vector. */
    fun derive(
        secret: ByteArray,
        salt: ByteArray,
        settings: Argon2Settings,
        pepper: ByteArray?,
        associatedData: ByteArray?,
    ): ByteArray {
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(settings.memoryKib)
            .withIterations(settings.passes)
            .withParallelism(settings.lanes)
            .withSalt(salt)
        pepper?.let(parameters::withSecret)
        associatedData?.let(parameters::withAdditional)
        val key = ByteArray(KEY_LENGTH)
        Argon2BytesGenerator().apply { init(parameters.build()) }.generateBytes(secret, key)
        return key
    }
}
