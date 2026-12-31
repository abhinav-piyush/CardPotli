package cardpotli.app.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import cardpotli.core.card.CardLock
import cardpotli.core.card.OpenedCard
import cardpotli.core.vault.Attempts
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.PinRules
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** What a check of the PIN or the second password gave. */
sealed interface UnlockResult {
    class Opened(val vault: Vault) : UnlockResult
    class WrongPin(val triesLeft: Int) : UnlockResult
    class WrongPassword(val triesLeft: Int) : UnlockResult
    class MustWait(val untilUptime: Long) : UnlockResult
    data object Damaged : UnlockResult
}

/** The vault file and the counters of wrong tries. Not thread safe: use it from one thread at a time. */
class VaultStore(private val context: Context) {
    val hardware = AndroidHardwareKeys(context)

    // Android never includes this folder in its own backups or phone-to-phone transfers.
    private val file = File(context.noBackupFilesDir, "vault")
    private val pinTries = Tries("attempts", UnlockResult::WrongPin)
    private val passwordTries = Tries("attempts-password", UnlockResult::WrongPassword)

    fun exists(): Boolean = file.exists()

    @Throws(IOException::class)
    fun read(): ByteArray = file.readBytes()

    /** After this returns, the vault is on disk and keys of older vaults are gone. If it throws, the old file is still there. */
    @Throws(IOException::class)
    fun write(vault: Vault) {
        write(vault.encode(), vault.hardwareKeyNames)
        // A deleted card, or one without its lock, must not leave its counter behind.
        val locked = vault.cards.filter { it.lock != null }.map { CARD_TRIES + it.id }
        context.noBackupFilesDir.listFiles { _, name -> name.startsWith(CARD_TRIES) && name !in locked }?.forEach(File::delete)
    }

    /** Opens the card list, and the secrets too if there is no second password. */
    @Throws(IOException::class, HardwareKeyException::class)
    fun unlock(pin: ByteArray): UnlockResult = pinTries.check { Vault.openWithPin(read(), pin, hardware) }

    /** Opens the secrets of a [vault] that the PIN has opened. */
    @Throws(IOException::class, HardwareKeyException::class)
    fun openSecrets(vault: Vault, password: ByteArray): UnlockResult =
        passwordTries.check { vault.openWithSecondPassword(password, hardware) }

    /**
     * Opens one card that has its own lock, and hands it to [onOpened]. Wrong tries are counted for each card alone,
     * so knowing the PIN of one card does not give new tries for another.
     */
    @Throws(IOException::class)
    fun openCard(vault: Vault, id: String, secret: ByteArray, onOpened: (OpenedCard) -> Unit): UnlockResult = cardTries(vault, id).check {
        val opened = vault.openCard(id, secret)
        opened?.let(onOpened)
        if (opened == null) VaultResult.Failed.WRONG_SECRET else VaultResult.Opened(vault)
    }

    private fun cardTries(vault: Vault, id: String): Tries {
        val isPin = vault.cards.first { it.id == id }.lock == CardLock.PIN
        return Tries(CARD_TRIES + id, if (isPin) UnlockResult::WrongPin else UnlockResult::WrongPassword)
    }

    /** Opens the file with everything that protects it. [password] is null only if the vault has none. */
    @Throws(IOException::class, HardwareKeyException::class)
    fun unlockAll(pin: ByteArray, password: ByteArray?): UnlockResult {
        val result = unlock(pin)
        if (result !is UnlockResult.Opened) return result
        check(result.vault.hasSecondPassword == (password != null))
        return if (password == null) result else openSecrets(result.vault, password)
    }

    /** Checks the current secrets, then replaces them. Unless it returns an opened vault, nothing has changed. */
    @Throws(IOException::class, HardwareKeyException::class)
    fun changeSecrets(pin: ByteArray, password: ByteArray?, newPin: ByteArray, newPassword: ByteArray?): UnlockResult {
        val result = unlockAll(pin, password)
        if (result !is UnlockResult.Opened) return result
        return try {
            UnlockResult.Opened(replaceSecrets(result.vault, newPin, newPassword))
        } finally {
            result.vault.close()
        }
    }

    /** Protects the vault with a new PIN and second password, and returns the new vault. If it throws, nothing has changed. */
    @Throws(IOException::class, HardwareKeyException::class)
    fun replaceSecrets(vault: Vault, pin: ByteArray, password: ByteArray?): Vault {
        val new = vault.rekey(pin, password, hardware)
        val bytes = new.encode()
        // The old file and its hardware keys may only go once the new secrets have opened the new file.
        if (!opens(bytes, pin, password)) throw HardwareKeyException(lost = false)
        // A caller that wipes its bytes too early, or passes none, would lock the cards with a secret that nobody can type.
        check(listOfNotNull(pin, password).all { it.size >= PinRules.MIN_LENGTH && 0.toByte() !in it }) { "Empty secret" }
        write(bytes, new.hardwareKeyNames)
        resetTries()
        return new
    }

    /** For a vault that has just got new secrets. */
    fun resetTries() {
        pinTries.reset()
        passwordTries.reset()
    }

    /** When the current wait for the PIN ends, or null if there is none. */
    fun waitUntil(): Long? = pinTries.waitUntil()

    /** When the current wait for the second password ends, or null if there is none. */
    fun passwordWaitUntil(): Long? = passwordTries.waitUntil()

    /** When the current wait for the lock of one card ends, or null if there is none. */
    fun cardWaitUntil(vault: Vault, id: String): Long? = cardTries(vault, id).waitUntil()

    private fun opens(bytes: ByteArray, pin: ByteArray, password: ByteArray?): Boolean {
        val vault = (Vault.openWithPin(bytes, pin, hardware) as? VaultResult.Opened)?.vault ?: return false
        if (password == null) return vault.canReadSecrets
        return !vault.canReadSecrets && vault.openWithSecondPassword(password, hardware) is VaultResult.Opened
    }

    private fun write(bytes: ByteArray, hardwareKeyNames: Set<String>) {
        file.replaceWith(bytes)
        try {
            hardware.keepOnly(hardwareKeyNames)
        } catch (_: Exception) {
            // The vault is safe. Old keys are tried again on the next save.
        }
    }

    /** Replaces the content in one step. If this throws, the old content is still there. */
    private fun File.replaceWith(bytes: ByteArray) {
        val new = File("$path.new")
        try {
            new.outputStream().use {
                it.write(bytes)
                it.fd.sync()
            }
            if (!new.readBytes().contentEquals(bytes)) throw IOException("The file reads back differently")
            Files.move(new.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            new.delete() // On a full disk it would take the last free space.
            throw e
        }
        try {
            // Makes the move itself safe from a power cut. Otherwise the old file could come back after its keys are deleted.
            FileChannel.open(toPath().parent, StandardOpenOption.READ).use { it.force(true) }
        } catch (_: IOException) {
            // The new content is in place, so this must not look like a failed save.
        }
    }

    /** Wrong tries of one secret in a row. The PIN, the second password and the lock of each card are counted separately. */
    private inner class Tries(name: String, private val wrong: (triesLeft: Int) -> UnlockResult) {
        private val file = File(context.noBackupFilesDir, name)

        fun check(open: () -> VaultResult): UnlockResult {
            val before = read()
            val wait = before.waitLeft(uptime(), bootCount())
            if (wait > 0) return UnlockResult.MustWait(uptime() + wait)

            // Saved first, so that killing the app during the check does not give a free try.
            val failed = before.afterFailure(uptime(), bootCount())
            save(failed)
            val result = try {
                open()
            } catch (e: Exception) {
                save(before) // A silent chip or an unreadable file is not a wrong try.
                throw e
            }
            return when (result) {
                is VaultResult.Opened -> {
                    reset()
                    UnlockResult.Opened(result.vault)
                }

                VaultResult.Failed.DAMAGED -> {
                    save(before)
                    UnlockResult.Damaged
                }

                VaultResult.Failed.WRONG_SECRET -> {
                    val nextWait = failed.waitLeft(uptime(), bootCount())
                    if (nextWait > 0) UnlockResult.MustWait(uptime() + nextWait) else wrong(failed.triesLeft)
                }
            }
        }

        /** Deleting works on a full disk too. If it ever fails, the count stays too high, never too low. */
        fun reset() {
            file.delete()
        }

        fun waitUntil(): Long? = read().waitLeft(uptime(), bootCount()).takeIf { it > 0 }?.let { uptime() + it }

        private fun read(): Attempts = if (file.exists()) Attempts.decode(file.readText()) else Attempts.NONE

        private fun save(attempts: Attempts) = file.replaceWith(attempts.encode().encodeToByteArray())
    }

    private fun uptime() = SystemClock.elapsedRealtime()

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private companion object {
        /** Followed by the id of the card, which is random. */
        const val CARD_TRIES = "attempts-card-"
    }
}
