package cardpotli.app.vault

import cardpotli.core.vault.Vault
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Replaces a vault that can no longer be opened. The damaged file stays in [folder] under another
 * name until the new vault is safely on disk, and comes back if that fails.
 */
@Throws(IOException::class)
fun VaultStore.replaceDamaged(folder: File, new: Vault) {
    val aside = File(folder, "vault-damaged")
    val damaged = read()
    FileOutputStream(aside).use {
        it.write(damaged)
        it.fd.sync()
    }
    if (!aside.readBytes().contentEquals(damaged)) throw IOException("The copy reads back differently")
    try {
        write(new)
    } catch (e: IOException) {
        aside.renameTo(File(folder, "vault"))
        throw e
    }
    aside.delete()
}
