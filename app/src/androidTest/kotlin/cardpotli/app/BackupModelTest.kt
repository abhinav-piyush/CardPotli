package cardpotli.app

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.app.vault.AndroidHardwareKeys
import cardpotli.core.backup.BackupContent
import cardpotli.core.backup.BackupFile
import cardpotli.core.backup.BackupResult
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardSecrets
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Backup and restore through the app model, with real encryption, real files and a second app that stores the backup. */
@RunWith(AndroidJUnit4::class)
class BackupModelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val folder = File(instrumentation.targetContext.cacheDir, "model-test")
    private val vaultFile = File(folder, "vault")
    private val application = object : Application() {
        init {
            attachBaseContext(instrumentation.targetContext)
        }

        override fun getNoBackupFilesDir() = folder
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$name-test", mode)
    }
    private var model = AppModel(application)
    private val pin get() = "274951".encodeToByteArray() // A new array each time, because the app wipes it.
    private val newPin get() = "830264".encodeToByteArray()
    private val visa = entry("4242424242424242", "Travel")
    private val amex = entry("378282246310005", "Fuel", pinned = true)
    private val jcb = entry("3566002020360505", "Trips")

    private fun entry(number: String, nickname: String, pinned: Boolean = false) = CardEntry(
        Card(Card.newId(), nickname, "Test Bank", CardNetwork.detect(number), CardKind.CREDIT, CardColour.TEAL, number.takeLast(4), pinned),
        CardSecrets(number, YearMonth.of(2029, 8), "123", "A TESTER", "Lounge"),
    )

    @Before
    fun start() = newPhone()

    @After
    fun cleanUp() {
        newPhone()
        AndroidHardwareKeys(application).keepOnly(emptySet())
    }

    private fun newPhone() {
        folder.deleteRecursively()
        assertTrue(folder.mkdirs())
        application.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        restartApp()
    }

    private fun restartApp() = onMain { model = AppModel(application) }

    private fun <T> onMain(call: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(call) }
        return result!!.getOrThrow()
    }

    /** Waits until the model is idle and [condition] holds. */
    private fun until(what: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 30_000
        while (!onMain { !model.isBusy && condition() }) {
            check(SystemClock.elapsedRealtime() < end) { "Never happened: $what, ${model.state}, ${model.restore}, ${model.notices}" }
            Thread.sleep(20)
        }
    }

    private val open get() = model.state as? AppState.Open
    private val names get() = onMain { assertNotNull(open).faces.map { it.card.nickname } }

    private fun createVault(vararg entries: CardEntry) {
        onMain { model.createVault(pin) }
        until("vault created") { open != null }
        onMain { model.confirmCodeWrittenDown() }
        for ((index, entry) in entries.reversed().withIndex()) {
            onMain { model.save(entry) {} }
            until("card saved") { open?.faces?.size == index + 1 }
        }
    }

    private fun unlock(with: ByteArray = pin) {
        onMain { model.unlock(with) }
        until("unlocked or refused") { model.state !is AppState.Locked || (model.state as AppState.Locked).problem != null }
    }

    /** What happens on the phone: the picker opens, the app locks, and the picker returns a place. */
    private fun backUp(place: Uri?) {
        onMain { model.makeBackup() }
        until("backup made") { model.picker == FilePicker.NEW }
        onMain {
            model.pickerOpened()
            model.lock()
            model.saveBackup(place)
        }
    }

    private fun backUpTo(file: TestFile, fault: String = "good"): BackupNotice {
        backUp(file.create().uri(fault))
        until("backup finished") { model.notices.isNotEmpty() }
        return onMain { model.notices.single().also { model.clearNotice() } }
    }

    private fun pick(file: TestFile) {
        onMain { model.readBackup(file.uri()) }
        until("file read") { model.restore != Restore.Reading }
    }

    private fun openBackup(code: RecoveryCode? = null) {
        val before = onMain { model.restore }
        onMain { model.openBackup(code) }
        until("backup opened or refused") { model.restore !== before || (before as? Restore.NeedsCode)?.isWrong == true }
    }

    /** Makes the app show the recovery code again. */
    private fun code(with: ByteArray = pin): RecoveryCode {
        application.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("code_confirmed").commit()
        onMain { model.lock() }
        unlock(with)
        return assertNotNull(onMain { open?.codeToWriteDown.also { model.confirmCodeWrittenDown() } })
    }

    // Making a backup

    @Test
    fun aBackupMadeWhileTheAppIsLockedHoldsEveryCard() {
        createVault(visa, amex)
        val code = code()
        val file = TestFile()
        assertNull(model.lastBackup)
        assertEquals(BackupNotice.SAVED, backUpTo(file))
        assertIs<AppState.Locked>(model.state)
        assertEquals(LocalDate.now(), model.lastBackup)
        assertFalse(model.changedSinceBackup)

        val opened = assertIs<BackupResult.Opened>(BackupFile.open(assertNotNull(file.content()), code))
        val content = assertNotNull(BackupContent.decodeOrNull(opened.payload))
        assertEquals(listOf(visa, amex).map { it.secrets.number }, content.entries.map { assertIs<CardEntry>(it).secrets.number })
        assertEquals(listOf(false, true), content.entries.map { it.card.pinned })
    }

    @Test
    fun aFailedBackupIsNotRememberedAsABackup() {
        createVault(visa)
        assertEquals(BackupNotice.NOT_SAVED, backUpTo(TestFile(), "refuses"))
        assertNull(model.lastBackup)
        assertFalse(model.isSavingBackup)
    }

    @Test
    fun aCancelledBackupSaysNothingAndTheNextOneWorks() {
        createVault(visa)
        backUp(null)
        assertTrue(model.notices.isEmpty())
        assertNull(model.lastBackup)
        unlock()
        assertEquals(BackupNotice.SAVED, backUpTo(TestFile()))
    }

    @Test
    fun aBackupIsLostIfAndroidEndsTheAppWhileThePickerIsOpen() {
        createVault(visa)
        onMain { model.makeBackup() }
        until("backup made") { model.picker == FilePicker.NEW }
        restartApp()
        val file = TestFile().create()
        onMain { model.saveBackup(file.uri()) }
        until("told") { model.notices == listOf(BackupNotice.INTERRUPTED) }
        assertNull(model.lastBackup)
        until("empty file deleted") { file.content() == null }
    }

    @Test
    fun lockingBeforeThePickerOpensDropsTheBackup() {
        createVault(visa)
        onMain {
            model.makeBackup()
            model.lock()
        }
        until("stopped") { true }
        assertNull(model.picker)
        unlock()
        onMain { model.makeBackup() }
        until("backup made") { model.picker == FilePicker.NEW }
        onMain { model.lock() }
        assertNull(model.picker)
        unlock()
        assertEquals(BackupNotice.SAVED, backUpTo(TestFile()))
    }

    @Test
    fun theAppCanBeUnlockedAndUsedWhileASlowAppStoresTheBackup() {
        createVault(visa)
        val file = TestFile()
        backUp(file.create().uri("slow"))
        assertTrue(model.isSavingBackup)
        unlock()
        assertNotNull(open)
        onMain {
            model.makeBackup() // A second one must wait.
            model.save(jcb) {}
        }
        until("card saved") { open?.faces?.size == 2 }
        until("backup finished") { model.notices.isNotEmpty() }
        assertEquals(listOf(BackupNotice.SAVED), model.notices)
        assertNull(model.picker)
        assertTrue(model.changedSinceBackup, "the new card is not in this backup")
    }

    @Test
    fun savingAndDeletingACardAreChangesButKeepingItOnTopIsNot() {
        createVault(visa)
        fun backUpAgain() {
            assertEquals(BackupNotice.SAVED, backUpTo(TestFile()))
            assertFalse(model.changedSinceBackup)
            unlock()
        }
        backUpAgain()
        onMain { model.setPinned(visa.card.id, true) }
        until("pinned") { open?.faces?.single()?.card?.pinned == true }
        assertFalse(model.changedSinceBackup)
        onMain { model.save(jcb) {} }
        until("saved") { open?.faces?.size == 2 }
        assertTrue(model.changedSinceBackup)
        backUpAgain()
        onMain { model.delete(jcb.card.id) {} }
        until("deleted") { open?.faces?.size == 1 }
        assertTrue(model.changedSinceBackup)
    }

    // Restoring into an open vault

    @Test
    fun aDeletedCardComesBackAndTheOtherStaysAsItIs() {
        createVault(visa, amex, jcb)
        val file = TestFile()
        backUpTo(file)
        unlock()
        onMain { model.delete(jcb.card.id) {} }
        until("deleted") { open?.faces?.size == 2 }
        val renamed = CardEntry(visa.card.copy(nickname = "My name"), visa.secrets)
        onMain { model.save(renamed) {} }
        until("renamed") { open?.faces?.any { it.card.nickname == "My name" } == true }

        onMain { model.lock() }
        pick(file)
        assertIs<Restore.NeedsCode>(model.restore)
        unlock()
        openBackup()
        assertEquals(Restore.Found(LocalDate.now(), cards = 3, new = 1, hasRoom = true), model.restore)
        onMain {
            model.addFromBackup()
            model.addFromBackup() // A double tap.
        }
        until("added") { model.restore is Restore.Done }
        assertEquals(Restore.Done(added = 1, skipped = 2), model.restore)
        assertEquals(listOf("Fuel", "My name", "Trips"), names)

        onMain { model.endRestore() }
        onMain { model.lock() }
        unlock()
        assertEquals(listOf("Fuel", "My name", "Trips"), names)
    }

    @Test
    fun aBackupWithAnotherCodeAsksForIt() {
        createVault(visa)
        val oldCode = code()
        val file = TestFile()
        backUpTo(file)
        newPhone()
        createVault(jcb)
        pick(file)
        openBackup()
        assertTrue(assertIs<Restore.NeedsCode>(model.restore).ownCodeTried)
        openBackup(RecoveryCode.generate())
        assertTrue(assertIs<Restore.NeedsCode>(model.restore).isWrong)
        openBackup(oldCode)
        assertEquals(Restore.Found(LocalDate.now(), cards = 1, new = 1, hasRoom = true), model.restore)
    }

    @Test
    fun unsuitableFilesEndTheRestoreWithAReason() {
        createVault(visa)
        val file = TestFile()
        val code = code()
        backUpTo(file)
        unlock()
        val good = assertNotNull(file.content())
        val empty = BackupFile.create(BackupContent(Instant.now(), emptyList()).encode(), code)
        val hostileDate = BackupContent(Instant.MAX, listOf(jcb)).encode()
        val cases = listOf(
            ByteArray(0) to BackupNotice.NOT_A_BACKUP,
            "just text".encodeToByteArray() to BackupNotice.NOT_A_BACKUP,
            good.copyOf().also { it[8] = 2 } to BackupNotice.NEWER_VERSION,
            good.copyOf(good.size - 1) to BackupNotice.DAMAGED,
            good.copyOf().also { it[good.size - 1] = (it[good.size - 1] + 1).toByte() } to BackupNotice.DAMAGED,
            BackupFile.create("{}".encodeToByteArray(), code) to BackupNotice.DAMAGED,
            empty to BackupNotice.EMPTY,
        )
        for ((bytes, notice) in cases) {
            pick(TestFile().create(bytes))
            if (model.restore != null) onMain { model.openBackup() }
            until("$notice") { model.notices.isNotEmpty() }
            assertEquals(listOf(notice), model.notices)
            assertNull(model.restore)
            onMain { model.clearNotice() }
        }
        onMain { model.readBackup(TestFile().uri()) }
        until("unreadable") { model.notices == listOf(BackupNotice.UNREADABLE) }

        pick(TestFile().create(BackupFile.create(hostileDate, code)))
        openBackup()
        assertEquals(LocalDate.now(), assertIs<Restore.Found>(model.restore).date)
    }

    // Locking, and files that are never used

    @Test
    fun onlyTheEncryptedFileSurvivesALock() {
        createVault(visa)
        val file = TestFile()
        backUpTo(file)
        unlock()
        onMain { model.delete(visa.card.id) {} }
        until("deleted") { open?.faces?.isEmpty() == true }

        pick(file)
        openBackup()
        assertIs<Restore.Found>(model.restore)
        onMain { model.lock() }
        val step = assertIs<Restore.NeedsCode>(model.restore)
        assertFalse(step.ownCodeTried)
        unlock()
        // The decrypted cards are gone, so there is nothing to add until the file is opened again.
        onMain { model.addFromBackup() }
        until("nothing") { true }
        assertTrue(names.isEmpty())
        openBackup()
        assertEquals(1, assertIs<Restore.Found>(model.restore).new)
    }

    @Test
    fun aTypedCodeDoesNotSurviveALock() {
        createVault(visa)
        val file = TestFile()
        backUpTo(file)
        newPhone()
        pick(file)
        onMain { assertIs<Restore.NeedsCode>(model.restore).typed = "0123456789" }
        onMain { model.lock() }
        assertEquals("", assertIs<Restore.NeedsCode>(model.restore).typed)
    }

    @Test
    fun aRestoreThatIsLockedWhileTheFileIsOpenedStartsAgain() {
        createVault(visa)
        val file = TestFile()
        backUpTo(file)
        unlock()
        pick(file)
        onMain {
            model.openBackup()
            model.lock()
        }
        until("stopped") { true }
        assertIs<Restore.NeedsCode>(model.restore)
        assertIs<AppState.Locked>(model.state)
        unlock()
        onMain { model.addFromBackup() }
        until("nothing") { true }
        assertIs<Restore.NeedsCode>(model.restore)
    }

    @Test
    fun aFileThatIsNotUsedIsDropped() {
        createVault(visa)
        val file = TestFile()
        backUpTo(file)
        unlock()

        fun assertDropped(how: String) {
            assertNull(model.restore, how)
            onMain { model.openBackup() }
            until("nothing") { true }
            assertNull(model.restore, how)
            onMain { model.lock() }
            unlock()
            assertNull(model.restore, how)
        }
        pick(file)
        onMain { model.endRestore() }
        assertDropped("cancelled")

        pick(file)
        openBackup()
        onMain { model.endRestore() }
        onMain { model.addFromBackup() }
        assertDropped("cancelled after opening")

        onMain {
            model.readBackup(file.uri())
            model.endRestore()
        }
        Thread.sleep(500)
        assertDropped("cancelled while reading")

        pick(file)
        onMain { model.dropOldRestore() }
        assertNotNull(model.restore)
        onMain { model.dropOldRestore(SystemClock.elapsedRealtime() + 31 * 60 * 1000) }
        assertDropped("forgotten")

        pick(file)
        onMain { model.readBackup(TestFile().create("text".encodeToByteArray()).uri()) }
        until("refused") { model.notices.isNotEmpty() }
        assertDropped("failed")
    }

    // Without a vault that opens

    @Test
    fun onANewPhoneAllCardsAndTheOldCodeComeBack() {
        createVault(visa, amex)
        val code = code()
        val file = TestFile()
        backUpTo(file)
        newPhone()
        assertEquals(AppState.FirstRun, model.state)
        pick(file)
        openBackup(code)
        assertEquals(2, assertIs<Restore.Found>(model.restore).cards)
        onMain { model.restoreVault(newPin) }
        until("restored") { open != null }
        assertNull(model.restore)
        assertNull(open?.codeToWriteDown, "the paper copy is still valid")
        assertEquals(LocalDate.now(), model.lastBackup)

        restartApp()
        unlock(newPin)
        assertEquals(listOf("Fuel", "Travel"), names)
        assertEquals("378282246310005", runBlocking { model.secrets(open!!.faces[0].card.id) }?.number)
        assertTrue(code.sameAs(code(newPin)))
    }

    @Test
    fun aRestoreThatCannotBeSavedLeavesTheNewPhoneAsItWas() {
        createVault(visa)
        val code = code()
        val file = TestFile()
        backUpTo(file)
        newPhone()
        pick(file)
        openBackup(code)
        val inTheWay = File(folder, "vault.new").also { File(it, "x").mkdirs() }
        onMain { model.restoreVault(pin) }
        until("failed") { model.message != null }
        assertEquals(AppState.FirstRun, model.state)
        assertFalse(application.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("code_confirmed"))
        inTheWay.deleteRecursively()
        onMain { model.restoreVault(pin) }
        until("restored") { open != null }
        assertEquals(listOf("Travel"), names)
    }

    /** Leaves the app locked with a damaged vault and an opened backup. */
    private fun openBackupOverDamagedVault(): Pair<ByteArray, ByteArray> {
        createVault(visa, amex)
        val code = code()
        val file = TestFile()
        backUpTo(file)
        val good = vaultFile.readBytes()
        val damaged = good.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        vaultFile.writeBytes(damaged)
        unlock()
        assertEquals(AppState.Locked(LockProblem.Damaged), model.state)
        pick(file)
        openBackup(code)
        assertIs<Restore.Found>(model.restore)
        return good to damaged
    }

    @Test
    fun aDamagedVaultIsReplacedOnlyOnceTheNewOneIsOnDisk() {
        val (_, damaged) = openBackupOverDamagedVault()
        val inTheWay = File(folder, "vault.new").also { File(it, "x").mkdirs() }
        onMain { model.restoreVault(pin) }
        until("failed") { model.message != null }
        assertContentEquals(damaged, vaultFile.readBytes())
        assertEquals(AppState.Locked(LockProblem.Damaged), model.state)

        inTheWay.deleteRecursively()
        val aside = File(folder, "vault-damaged").also { File(it, "x").mkdirs() } // The copy itself fails.
        onMain { model.restoreVault(pin) }
        until("failed") { model.message != null }
        assertContentEquals(damaged, vaultFile.readBytes())

        aside.deleteRecursively()
        onMain { model.restoreVault(pin) }
        until("restored") { open != null }
        assertEquals(listOf("Fuel", "Travel"), names)
        assertEquals(listOf("vault"), folder.list()?.toList()) // No copies and no old try counters are left.
        restartApp()
        unlock()
        assertEquals(listOf("Fuel", "Travel"), names)
    }

    @Test
    fun aVaultThatStillOpensIsNeverReplaced() {
        val (good, _) = openBackupOverDamagedVault()
        vaultFile.writeBytes(good) // As if reading it had failed only once.
        onMain { model.restoreVault(pin) }
        until("kept") { model.state == AppState.NeedsNewPin }
        assertContentEquals(good, vaultFile.readBytes())
        assertIs<Restore.NeedsCode>(model.restore)
    }

    @Test
    fun aLockedVaultIsNeverReplaced() {
        createVault(visa)
        val code = code()
        val file = TestFile()
        backUpTo(file)
        val before = vaultFile.readBytes()
        pick(file)
        openBackup(code)
        onMain { model.restoreVault(newPin) }
        until("refused") { model.restore is Restore.NeedsCode }
        assertContentEquals(before, vaultFile.readBytes())
        assertIs<AppState.Locked>(model.state)
    }

    // What the app says about the backup

    private val coverage get() = onMain { model.backupCoverage }
    private fun hint(cards: Int = 3): Int? = onMain { model.backupHint(cards) ?: 0 }.takeIf { it != 0 }

    @Test
    fun theAppKnowsWhetherTheBackupHoldsTheCards() {
        createVault(visa, amex)
        assertEquals(BackupCoverage.NONE, coverage)
        assertNull(hint(cards = 2))
        assertEquals(R.string.backup_none, hint(cards = 3))
        val code = code()
        val file = TestFile()
        assertEquals(BackupNotice.SAVED, backUpTo(file))
        assertEquals(BackupCoverage.CURRENT, coverage)
        assertNull(hint())

        unlock()
        onMain { model.save(jcb) {} }
        until("card saved") { open?.faces?.size == 3 }
        assertEquals(BackupCoverage.OUTDATED, coverage)
        assertEquals(R.string.backup_changed, hint())

        newPhone()
        pick(file)
        openBackup(code)
        onMain { model.restoreVault(pin) }
        until("restored") { open != null }
        assertEquals(BackupCoverage.CURRENT, coverage)
        assertNull(hint())
    }

    @Test
    fun cardsAddedFromABackupMakeTheLastBackupOutdated() {
        createVault(visa, amex)
        val file = TestFile()
        backUpTo(file)
        unlock()
        onMain { model.delete(visa.card.id) {} }
        until("deleted") { open?.faces?.size == 1 }
        backUpTo(TestFile())
        assertEquals(BackupCoverage.CURRENT, coverage)
        unlock()
        pick(file)
        openBackup()
        onMain { model.addFromBackup() }
        until("added") { open?.faces?.size == 2 }
        assertEquals(BackupCoverage.OUTDATED, coverage)
    }
}
