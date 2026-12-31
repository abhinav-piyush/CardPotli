package cardpotli.app.vault

import androidx.test.ext.junit.runners.AndroidJUnit4
import cardpotli.app.TestPhone
import cardpotli.app.TestPhone.Companion.NEW_PASSWORD
import cardpotli.app.TestPhone.Companion.NEW_PIN
import cardpotli.app.TestPhone.Companion.PASSWORD
import cardpotli.app.TestPhone.Companion.PIN
import cardpotli.app.bytes
import cardpotli.core.crypto.Argon2Settings
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.system.measureTimeMillis
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The whole path with the real key storage, the real Argon2id and real files. */
@RunWith(AndroidJUnit4::class)
class VaultStoreTest {
    private val phone = TestPhone()
    private val entry = phone.entry

    /** A new one each time, as after a restart of the app. */
    private val store get() = phone.store

    @After
    fun cleanUp() = phone.cleanUp()

    private fun unlock(pin: String) = store.unlock(pin.bytes)

    private fun opened(pin: String) = assertIs<UnlockResult.Opened>(unlock(pin)).vault

    private fun openSecrets(password: String, vault: Vault = opened(PIN)) = store.openSecrets(vault, password.bytes)

    private fun change(pin: String, password: String?, newPin: String, newPassword: String?) = store.changeSecrets(
        pin.bytes,
        password?.bytes,
        newPin.bytes,
        newPassword?.bytes,
    )

    private fun assertOpensAll(pin: String, password: String?) {
        val vault = assertIs<UnlockResult.Opened>(store.unlockAll(pin.bytes, password?.bytes)).vault
        assertEquals(password != null, vault.hasSecondPassword)
        assertEquals(listOf(entry.card), vault.cards)
        assertEquals(entry.secrets.number, assertNotNull(vault.secrets(entry.card.id)).number)
        assertTrue(assertNotNull(vault.recoveryCode()).sameAs(phone.code))
    }

    @Test
    fun aSavedCardComesBackAfterARestart() {
        assertFalse(store.exists())
        phone.createVault()
        assertTrue(store.exists())
        val vault = opened(PIN)
        assertEquals(listOf(entry.card), vault.cards)
        assertEquals(entry.secrets.number, assertNotNull(vault.secrets(entry.card.id)).number)
        assertEquals(entry.secrets.notes, vault.secrets(entry.card.id)?.notes)
    }

    // Wrong tries

    @Test
    fun theFourthWrongPinStartsAWaitThatARightPinCannotSkip() {
        phone.createVault()
        for (left in listOf(3, 2, 1)) assertEquals(left, assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN)).triesLeft)
        assertIs<UnlockResult.MustWait>(unlock(NEW_PIN))
        assertIs<UnlockResult.MustWait>(unlock(PIN))
        assertNotNull(store.waitUntil())
        // Changing a secret is no way around the wait.
        assertIs<UnlockResult.MustWait>(change(PIN, null, NEW_PIN, null))
    }

    @Test
    fun aRightPinResetsTheCount() {
        phone.createVault()
        repeat(3) { unlock(NEW_PIN) }
        opened(PIN)
        assertEquals(3, assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN)).triesLeft)
    }

    @Test
    fun theSecondPasswordHasItsOwnCount() {
        phone.createVault(PASSWORD)
        for (left in listOf(3, 2)) assertEquals(left, assertIs<UnlockResult.WrongPassword>(openSecrets(NEW_PASSWORD)).triesLeft)
        // Each call above typed the right PIN, which must not give new tries. Wrong PINs must not take any.
        assertEquals(3, assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN)).triesLeft)
        assertEquals(1, assertIs<UnlockResult.WrongPassword>(openSecrets(NEW_PASSWORD)).triesLeft)
        assertIs<UnlockResult.MustWait>(openSecrets(NEW_PASSWORD))
        assertIs<UnlockResult.MustWait>(openSecrets(PASSWORD))
        assertNotNull(store.passwordWaitUntil())
        assertIs<UnlockResult.MustWait>(change(PIN, PASSWORD, NEW_PIN, null))

        assertNull(store.waitUntil())
        opened(PIN)
    }

    @Test
    fun aRightPasswordResetsOnlyItsOwnCount() {
        phone.createVault(PASSWORD)
        val vault = opened(PIN)
        repeat(3) { openSecrets(NEW_PASSWORD, vault) }
        repeat(2) { unlock(NEW_PIN) }
        assertIs<UnlockResult.Opened>(openSecrets(PASSWORD, vault))
        assertEquals(3, assertIs<UnlockResult.WrongPassword>(openSecrets(NEW_PASSWORD, vault)).triesLeft)
        assertEquals(1, assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN)).triesLeft)
    }

    /** Killing the app during the check must not give a free try, so the failure is on disk long before the answer. */
    @Test
    fun aTryIsCountedBeforeItIsChecked() {
        phone.createVault(PASSWORD, Argon2Settings.STANDARD)
        val vault = opened(PIN)
        for ((file, check) in listOf(
            phone.pinTries to { unlock(PIN) },
            phone.passwordTries to { openSecrets(PASSWORD, vault) },
        )) {
            assertFalse(file.exists())
            var result: UnlockResult? = null
            val checking = thread { result = check() }
            while (!file.exists() && checking.isAlive) Thread.sleep(1)
            val counted = file.readText()
            Thread.sleep(50)
            assertTrue(checking.isAlive, "counted too late")
            assertTrue(counted.startsWith("1 "), counted)
            checking.join()
            assertIs<UnlockResult.Opened>(result)
            assertFalse(file.exists())
        }
    }

    @Test
    fun aTryThatCannotBeCountedIsNotChecked() {
        phone.createVault(PASSWORD)
        val vault = opened(PIN)
        phone.withFailingSave("attempts") { assertFailsWith<IOException> { unlock(PIN) } }
        phone.withFailingSave("attempts-password") { assertFailsWith<IOException> { openSecrets(PASSWORD, vault) } }
        assertOpensAll(PIN, PASSWORD)
    }

    @Test
    fun aLostKeyIsNotCountedAsAWrongPinAndTheCodeRepairsIt() {
        phone.createVault(PASSWORD)
        store.hardware.keepOnly(emptySet())
        repeat(6) { assertTrue(assertFailsWith<HardwareKeyException> { unlock(PIN) }.lost) }

        val recovered = assertIs<VaultResult.Opened>(Vault.openWithRecoveryCode(store.read(), phone.code)).vault
        store.replaceSecrets(recovered, NEW_PIN.bytes, null)
        assertOpensAll(NEW_PIN, null)
    }

    @Test
    fun aLostPasswordKeyIsNotCountedAsAWrongPassword() {
        phone.createVault(PASSWORD)
        val vault = opened(PIN)
        // Leaves only the key of the PIN.
        val pinKey = phone.keyNames.single { name ->
            runCatching {
                val before = store.read()
                before.indexOf(name.removePrefix("vault-").hexToByteArray()) in 10..58
            }.getOrDefault(false)
        }
        store.hardware.keepOnly(setOf(pinKey))
        repeat(6) { assertTrue(assertFailsWith<HardwareKeyException> { openSecrets(PASSWORD, vault) }.lost) }
        assertNull(store.passwordWaitUntil())
        opened(PIN)
    }

    private fun ByteArray.indexOf(part: ByteArray) =
        (0..size - part.size).first { start -> part.indices.all { this[start + it] == part[it] } }

    @Test
    fun aDamagedFileIsReportedAndNotCounted() {
        phone.createVault()
        phone.vaultFile.writeBytes(phone.vaultFile.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        repeat(6) { assertIs<UnlockResult.Damaged>(unlock(PIN)) }
    }

    // What the PIN alone gives

    @Test
    fun withASecondPasswordThePinGivesNoSecretAndNoRecoveryCode() {
        phone.createVault(PASSWORD)
        val vault = opened(PIN)
        assertEquals(listOf(entry.card), vault.cards)
        assertFalse(vault.canReadSecrets)
        assertNull(vault.secrets(entry.card.id))
        assertNull(vault.recoveryCode())

        assertIs<UnlockResult.WrongPassword>(openSecrets(PIN, vault))
        assertFalse(vault.canReadSecrets)
        val all = assertIs<UnlockResult.Opened>(openSecrets(PASSWORD, vault)).vault
        assertEquals(entry.secrets.number, all.secrets(entry.card.id)?.number)
    }

    // Changing secrets

    @Test
    fun aNewPinReplacesTheOldOneAndKeepsTheSecondPassword() {
        phone.createVault(PASSWORD)
        assertIs<UnlockResult.Opened>(change(PIN, PASSWORD, NEW_PIN, PASSWORD))
        assertIs<UnlockResult.WrongPin>(unlock(PIN))
        assertNull(opened(NEW_PIN).secrets(entry.card.id))
        assertOpensAll(NEW_PIN, PASSWORD)
    }

    @Test
    fun theSecondPasswordCanBeTurnedOnChangedAndTurnedOff() {
        phone.createVault()
        assertIs<UnlockResult.Opened>(change(PIN, null, PIN, PASSWORD))
        assertNull(opened(PIN).secrets(entry.card.id))
        assertOpensAll(PIN, PASSWORD)
        assertEquals(2, phone.keyNames.size)

        assertIs<UnlockResult.Opened>(change(PIN, PASSWORD, PIN, NEW_PASSWORD))
        assertIs<UnlockResult.WrongPassword>(openSecrets(PASSWORD))
        assertOpensAll(PIN, NEW_PASSWORD)
        assertEquals(2, phone.keyNames.size)

        assertIs<UnlockResult.Opened>(change(PIN, NEW_PASSWORD, PIN, null))
        assertOpensAll(PIN, null)
        assertEquals(1, phone.keyNames.size)
    }

    @Test
    fun aWrongPinOrPasswordChangesNothing() {
        phone.createVault(PASSWORD)
        val before = store.read()
        assertIs<UnlockResult.WrongPin>(change(NEW_PIN, PASSWORD, NEW_PIN, null))
        assertIs<UnlockResult.WrongPassword>(change(PIN, NEW_PASSWORD, NEW_PIN, null))
        // Leaving the password out is a mistake in the app, not a way in.
        assertFailsWith<IllegalStateException> { change(PIN, null, NEW_PIN, null) }
        assertContentEquals(before, store.read())
        assertOpensAll(PIN, PASSWORD)
    }

    /** Nobody could type such a secret, so the cards would be gone except for the recovery code. */
    @Test
    fun anEmptyOrWipedSecretIsNeverUsed() {
        phone.createVault()
        val before = store.read()
        val vault = opened(PIN)
        for ((pin, password) in listOf(
            ByteArray(0) to null,
            ByteArray(6) to null,
            PIN.bytes to ByteArray(0),
            PIN.bytes to ByteArray(7),
        )) {
            assertFailsWith<IllegalStateException> { store.replaceSecrets(vault, pin, password) }
        }
        assertContentEquals(before, store.read())
        assertOpensAll(PIN, null)
    }

    @Test
    fun anOldCopyOfTheFileDoesNotOpenWithTheOldPin() {
        phone.createVault()
        val oldFile = store.read()
        change(PIN, null, NEW_PIN, null)
        phone.vaultFile.writeBytes(oldFile)
        assertTrue(assertFailsWith<HardwareKeyException> { unlock(PIN) }.lost)
    }

    @Test
    fun theRecoveryCodeGivesANewPinWithoutAPasswordAndClearsBothCounts() {
        phone.createVault(PASSWORD)
        val vault = opened(PIN)
        repeat(4) { openSecrets(NEW_PASSWORD, vault) }
        repeat(4) { unlock(NEW_PIN) }
        val recovered = assertIs<VaultResult.Opened>(Vault.openWithRecoveryCode(store.read(), phone.code)).vault
        store.replaceSecrets(recovered, NEW_PIN.bytes, null)
        assertNull(store.waitUntil())
        assertNull(store.passwordWaitUntil())
        assertOpensAll(NEW_PIN, null)
        assertFalse(phone.passwordTries.exists())
    }

    // Interrupted and failed changes

    @Test
    fun aChangeThatCannotBeSavedLeavesTheOldVaultWorking() {
        phone.createVault(PASSWORD)
        val before = store.read()
        phone.withFailingSave("vault") { assertFailsWith<IOException> { change(PIN, PASSWORD, NEW_PIN, null) } }
        assertContentEquals(before, store.read())
        assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN))
        assertOpensAll(PIN, PASSWORD)

        assertIs<UnlockResult.Opened>(change(PIN, PASSWORD, NEW_PIN, null))
        assertOpensAll(NEW_PIN, null)
    }

    /** Killed while the new file was being written: the old file is in place and keys of the new one are left over. */
    @Test
    fun anAppKilledBeforeTheFileIsReplacedKeepsTheOldSecrets() {
        phone.createVault(PASSWORD)
        val vault = assertIs<UnlockResult.Opened>(openSecrets(PASSWORD)).vault
        val new = vault.rekey(NEW_PIN.bytes, null, store.hardware).encode()
        File(phone.folder, "vault.new").writeBytes(new.copyOf(new.size / 2))

        assertIs<UnlockResult.WrongPin>(unlock(NEW_PIN))
        assertOpensAll(PIN, PASSWORD)
        assertEquals(3, phone.keyNames.size)
        store.write(assertIs<UnlockResult.Opened>(openSecrets(PASSWORD)).vault)
        assertEquals(2, phone.keyNames.size)
        assertOpensAll(PIN, PASSWORD)
    }

    /** Killed right after the new file was put in place: old keys and counts are still there. */
    @Test
    fun anAppKilledAfterTheFileIsReplacedHasTheNewSecrets() {
        phone.createVault(PASSWORD)
        val vault = assertIs<UnlockResult.Opened>(openSecrets(PASSWORD)).vault
        phone.vaultFile.writeBytes(vault.rekey(NEW_PIN.bytes, null, store.hardware).encode())

        assertIs<UnlockResult.WrongPin>(unlock(PIN))
        assertOpensAll(NEW_PIN, null)
        store.write(opened(NEW_PIN))
        assertEquals(1, phone.keyNames.size)
        assertOpensAll(NEW_PIN, null)
    }

    /** The chip loses the new key after it was used once. The old file must not be replaced by one that never opens again. */
    @Test
    fun aNewFileThatDoesNotOpenIsNotUsed() {
        phone.createVault(settings = Argon2Settings.STANDARD)
        val vault = opened(PIN)
        val before = store.read()
        val oldKeys = phone.keyNames
        val oneHash = measureTimeMillis { opened(PIN) }
        val losing = thread {
            while (phone.keyNames == oldKeys) Thread.sleep(1)
            Thread.sleep(2 * oneHash) // The key was used after one hash, and is needed again after three.
            store.hardware.keepOnly(oldKeys)
        }
        assertFailsWith<HardwareKeyException> { store.replaceSecrets(vault, NEW_PIN.bytes, null) }
        losing.join()
        assertContentEquals(before, store.read())
        assertOpensAll(PIN, null)
    }
}
