package cardpotli.app.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import cardpotli.core.vault.Attempts
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import java.io.File
import java.io.IOException
import java.security.KeyStoreException

sealed interface UnlockResult {
    class Opened(val vault: Vault) : UnlockResult
    class WrongPin(val triesLeft: Int) : UnlockResult
    class MustWait(val untilUptime: Long) : UnlockResult
    data object Damaged : UnlockResult
}

/** The vault file and the wrong PIN counter. Not thread safe: use it from one thread at a time. */
class VaultStore(private val context: Context) {
    val hardware = AndroidHardwareKeys(context)

    // Android never includes this folder in its own backups or phone-to-phone transfers.
    private val file = AtomicFile(File(context.noBackupFilesDir, "vault"))
    private val attemptsFile = AtomicFile(File(context.noBackupFilesDir, "attempts"))

    fun exists(): Boolean = file.baseFile.exists()

    @Throws(IOException::class)
    fun read(): ByteArray = file.readFully()

    /** After this returns, the vault is on disk and keys of older vaults are gone. */
    @Throws(IOException::class)
    fun write(vault: Vault) {
        val bytes = vault.encode()
        file.replaceWith(bytes)
        if (!file.readFully().contentEquals(bytes)) throw IOException("The file reads back differently")
        try {
            hardware.keepOnly(vault.hardwareKeyNames)
        } catch (_: KeyStoreException) {
            // The vault is safe. Old keys are tried again on the next save.
        }
    }

    @Throws(IOException::class, HardwareKeyException::class)
    fun unlock(pin: ByteArray): UnlockResult {
        val before = readAttempts()
        val wait = before.waitLeft(uptime(), bootCount())
        if (wait > 0) return UnlockResult.MustWait(uptime() + wait)

        // Saved first, so that killing the app during the check does not give a free try.
        val failed = before.afterFailure(uptime(), bootCount())
        writeAttempts(failed)
        val result = try {
            Vault.openWithPin(read(), pin, hardware)
        } catch (e: Exception) {
            writeAttempts(before) // A silent chip or an unreadable file is not a wrong PIN.
            throw e
        }
        return when (result) {
            is VaultResult.Opened -> {
                resetAttempts()
                UnlockResult.Opened(result.vault)
            }

            VaultResult.Failed.DAMAGED -> {
                writeAttempts(before)
                UnlockResult.Damaged
            }

            VaultResult.Failed.WRONG_SECRET -> {
                val nextWait = failed.waitLeft(uptime(), bootCount())
                if (nextWait > 0) UnlockResult.MustWait(uptime() + nextWait) else UnlockResult.WrongPin(failed.triesLeft)
            }
        }
    }

    @Throws(IOException::class)
    fun resetAttempts() = writeAttempts(Attempts.NONE)

    /** When the current wait ends, or null if there is none. */
    fun waitUntil(): Long? = readAttempts().waitLeft(uptime(), bootCount()).takeIf { it > 0 }?.let { uptime() + it }

    private fun readAttempts(): Attempts =
        if (attemptsFile.baseFile.exists()) Attempts.decode(attemptsFile.readFully().decodeToString()) else Attempts.NONE

    private fun writeAttempts(attempts: Attempts) = attemptsFile.replaceWith(attempts.encode().encodeToByteArray())

    private fun AtomicFile.replaceWith(bytes: ByteArray) {
        val stream = startWrite()
        try {
            stream.write(bytes)
            finishWrite(stream)
        } catch (e: IOException) {
            failWrite(stream)
            throw e
        }
    }

    private fun uptime() = SystemClock.elapsedRealtime()

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}
