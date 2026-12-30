package cardpotli.app.vault

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardSecrets
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The whole path with the real key storage, the real Argon2id and real files. */
@RunWith(AndroidJUnit4::class)
class VaultStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "vault-test")
    private val testContext = object : ContextWrapper(context) {
        override fun getNoBackupFilesDir() = folder
    }
    private val store get() = VaultStore(testContext)

    private val pin get() = "274951".encodeToByteArray()
    private val wrong get() = "274952".encodeToByteArray()
    private val code = RecoveryCode.generate()
    private val entry = CardEntry(
        Card(Card.newId(), "Travel", "Test Bank", CardNetwork.VISA, CardKind.CREDIT, CardColour.TEAL, "4242"),
        CardSecrets("4242424242424242", YearMonth.of(2029, 8), "123", "A TESTER", "Lounge \u20B9"),
    )

    @Before
    fun start() {
        folder.deleteRecursively()
        assertTrue(folder.mkdirs())
    }

    @After
    fun cleanUp() {
        store.hardware.keepOnly(emptySet())
        folder.deleteRecursively()
    }

    private fun createVault() = store.run {
        assertFalse(exists())
        write(Vault.create(pin, code, hardware).save(entry))
        assertTrue(exists())
    }

    @Test
    fun aSavedCardComesBackAfterARestart() {
        createVault()
        val vault = assertIs<UnlockResult.Opened>(store.unlock(pin)).vault
        assertEquals(listOf(entry.card), vault.cards)
        assertEquals(entry.secrets.number, assertNotNull(vault.secrets(entry.card.id)).number)
        assertEquals(entry.secrets.notes, vault.secrets(entry.card.id)?.notes)
    }

    @Test
    fun theFourthWrongPinStartsAWaitThatARightPinCannotSkip() {
        createVault()
        for (left in listOf(3, 2, 1)) assertEquals(left, assertIs<UnlockResult.WrongPin>(store.unlock(wrong)).triesLeft)
        assertIs<UnlockResult.MustWait>(store.unlock(wrong))
        assertIs<UnlockResult.MustWait>(store.unlock(pin))
        assertNotNull(store.waitUntil())
    }

    @Test
    fun aRightPinResetsTheCount() {
        createVault()
        repeat(3) { store.unlock(wrong) }
        assertIs<UnlockResult.Opened>(store.unlock(pin))
        assertEquals(3, assertIs<UnlockResult.WrongPin>(store.unlock(wrong)).triesLeft)
    }

    @Test
    fun aLostKeyIsNotCountedAsAWrongPinAndTheCodeRepairsIt() {
        createVault()
        store.hardware.keepOnly(emptySet())
        repeat(6) { assertTrue(assertFailsWith<HardwareKeyException> { store.unlock(pin) }.lost) }

        val opened = assertIs<VaultResult.Opened>(Vault.openWithRecoveryCode(store.read(), code)).vault
        store.write(opened.rekey("830264".encodeToByteArray(), null, store.hardware))
        assertEquals(listOf(entry.card), assertIs<UnlockResult.Opened>(store.unlock("830264".encodeToByteArray())).vault.cards)
    }

    @Test
    fun aDamagedFileIsReportedAndNotCounted() {
        createVault()
        val file = File(folder, "vault")
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        repeat(6) { assertIs<UnlockResult.Damaged>(store.unlock(pin)) }
    }

    @Test
    fun changingThePinDeletesTheOldKey() {
        createVault()
        val oldFile = store.read()
        val opened = assertIs<UnlockResult.Opened>(store.unlock(pin)).vault
        store.write(opened.rekey("830264".encodeToByteArray(), null, store.hardware))
        File(folder, "vault").writeBytes(oldFile)
        assertTrue(assertFailsWith<HardwareKeyException> { store.unlock(pin) }.lost)
    }
}
