package cardpotli.app.vault

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.KeyStoreException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.HardwareKeys
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac

/** Keys in the phone's security chip (StrongBox) or, if it has none, its secure processor area. */
class AndroidHardwareKeys(context: Context) : HardwareKeys {
    private val hasStrongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    private val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun create(name: String) {
        if (hasStrongBox) {
            try {
                return createAndTest(name, strongBox = true)
            } catch (_: Exception) {
                // Some phones announce StrongBox but fail to use it, so try again without it.
            }
        }
        try {
            createAndTest(name, strongBox = false)
        } catch (e: Exception) {
            throw HardwareKeyException(lost = false, cause = e)
        }
    }

    override fun hmac(name: String, input: ByteArray): ByteArray {
        var attempt = 1
        while (true) {
            try {
                return calculate(name, input)
            } catch (e: HardwareKeyException) {
                throw e
            } catch (e: Exception) { // Phones throw many undocumented types here.
                if (attempt++ == MAX_ATTEMPTS || isPermanent(e)) throw HardwareKeyException(lost = false, cause = e)
                Thread.sleep(RETRY_DELAY_MS)
            }
        }
    }

    /** Deletes the keys of replaced PINs and passwords. Call it only once the new vault is on disk. */
    fun keepOnly(names: Set<String>) {
        keyStore.aliases().toList().filter { it !in names }.forEach(keyStore::deleteEntry)
    }

    private fun createAndTest(name: String, strongBox: Boolean) {
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN)
            .setIsStrongBoxBacked(strongBox)
            // Earlier versions could lose such keys when the screen lock was changed.
            .setUnlockedDeviceRequired(Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply { init(spec) }.generateKey()
        val input = ByteArray(OUTPUT_LENGTH) { it.toByte() }
        check(calculate(name, input).contentEquals(calculate(name, input)))
    }

    private fun calculate(name: String, input: ByteArray): ByteArray {
        val key = keyStore.getKey(name, null) ?: throw HardwareKeyException(lost = true)
        val result = Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).apply { init(key) }.doFinal(input)
        check(result.size == OUTPUT_LENGTH)
        return result
    }

    private fun isPermanent(error: Exception): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val cause = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<KeyStoreException>().firstOrNull()
        return cause != null && !cause.isTransientFailure
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val OUTPUT_LENGTH = 32
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 200L
    }
}
