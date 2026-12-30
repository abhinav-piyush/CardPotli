package cardpotli.app

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.app.vault.AndroidHardwareKeys
import cardpotli.app.vault.VaultStore
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardSecrets
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.vault.Vault
import java.io.File
import java.security.KeyStore
import java.time.YearMonth
import kotlin.test.assertTrue

internal val String.bytes get() = encodeToByteArray()

/** The app's own folder and settings, but separate ones for tests. The key storage is the real one. */
class TestPhone : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
    val folder = File(cacheDir, "vault-test")
    val vaultFile = File(folder, "vault")
    val passwordTries = File(folder, "attempts-password")
    val pinTries = File(folder, "attempts")

    val code = RecoveryCode.generate()
    val entry = CardEntry(
        Card(Card.newId(), "Travel", "Test Bank", CardNetwork.VISA, CardKind.CREDIT, CardColour.TEAL, "4242"),
        CardSecrets("4242424242424242", YearMonth.of(2029, 8), "123", "A TESTER", "Lounge \u20B9"),
    )

    val store get() = VaultStore(this)
    val keyNames get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.aliases().toList().toSet()

    init {
        folder.deleteRecursively()
        assertTrue(folder.mkdirs())
        getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().putBoolean("code_confirmed", true).commit()
    }

    override fun getNoBackupFilesDir() = folder

    override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("test-$name", mode)!!

    /** The weakest allowed [settings] make the tests faster. A change through the app always writes the normal ones. */
    fun createVault(password: String? = null, settings: Argon2Settings = Argon2Settings(memoryKib = 19_456, passes = 2, lanes = 1)) =
        store.run {
            val vault = Vault.create(PIN.bytes, code, hardware, listOf(entry), settings)
            write(if (password == null) vault else vault.rekey(PIN.bytes, password.bytes, hardware, code, settings))
        }

    /** Every save of [name] fails until [action] is over. */
    fun <T> withFailingSave(name: String, action: () -> T): T {
        val blocked = File(folder, "$name.new")
        assertTrue(File(blocked, "in-the-way").mkdirs())
        return try {
            action()
        } finally {
            blocked.deleteRecursively()
        }
    }

    fun cleanUp() {
        AndroidHardwareKeys(this).keepOnly(emptySet())
        folder.deleteRecursively()
        deleteSharedPreferences("test-settings")
    }

    companion object {
        const val PIN = "274951"
        const val NEW_PIN = "830264"
        const val PASSWORD = "tea4two"
        const val NEW_PASSWORD = "caf\u00E9 42"
    }
}
