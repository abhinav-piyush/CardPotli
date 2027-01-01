package cardpotli.app

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.app.TestPhone.Companion.NEW_PASSWORD
import cardpotli.app.TestPhone.Companion.NEW_PIN
import cardpotli.app.TestPhone.Companion.PASSWORD
import cardpotli.app.TestPhone.Companion.PIN
import cardpotli.app.ui.SecretsGate
import cardpotli.app.vault.UnlockResult
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.vault.Vault
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The app without its screens: what happens to the cards and locks when secrets are typed, changed or interrupted. */
@RunWith(AndroidJUnit4::class)
class AppModelTest {
    private val phone = TestPhone()
    private val cardId = phone.entry.card.id
    private lateinit var model: AppModel

    private val open get() = assertIs<AppState.Open>(model.state)

    @After
    fun cleanUp() {
        onMain { model.lock() }
        settle()
        phone.cleanUp()
    }

    private fun <T : Any> onMain(action: () -> T): T {
        lateinit var result: T
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = action() }
        return result
    }

    /** Waits for the job in progress and for the wiping after a lock. */
    private fun settle() {
        val end = System.currentTimeMillis() + 60_000
        while (onMain { model.isBusy }) {
            check(System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
        secrets()
    }

    private fun secrets() = runBlocking { model.secrets(cardId) }

    private fun unlock(pin: String) {
        onMain { model.unlock(pin.bytes) }
        settle()
    }

    private fun startLocked(password: String?) {
        phone.createVault(password)
        model = onMain {
            AppModel(object : Application() {
                init {
                    attachBaseContext(phone)
                }
            })
        }
    }

    private fun start(password: String?) {
        startLocked(password)
        unlock(PIN)
        assertEquals(password != null, open.secretsLocked)
    }

    /** Runs one of the functions with a result, and returns that result. */
    private fun resultOf(action: ((LockProblem?) -> Unit) -> Unit): LockProblem? {
        val results = mutableListOf<LockProblem?>()
        onMain { action(results::add) }
        settle()
        return results.single()
    }

    private fun openSecrets(password: String) = resultOf { model.openSecrets(password.bytes, it) }

    private fun assertOpensAll(pin: String, password: String?): Vault {
        val vault = assertIs<UnlockResult.Opened>(phone.store.unlockAll(pin.bytes, password?.bytes)).vault
        assertEquals(phone.entry.secrets.number, vault.secrets(cardId)?.number)
        return vault
    }

    /** Saves with the keys that are in memory now. If one of them was wiped, the file would never open again. */
    private fun assertCanSave(pin: String, password: String?) {
        val pinned = !open.faces.single().card.pinned
        onMain { model.setPinned(cardId, pinned) }
        settle()
        assertEquals(pinned, assertOpensAll(pin, password).cards.single().pinned)
    }

    // What the wallet explains

    @Test
    fun theWalletExplainsItsGesturesTheFirstTenTimes() {
        startLocked(password = null)
        repeat(10) {
            if (it == 0) unlock(NEW_PIN) // A wrong PIN does not count.
            unlock(PIN)
            assertTrue(model.showsHints, "opening ${it + 1}")
            onMain { model.lock() }
            settle()
        }
        repeat(2) {
            unlock(PIN)
            assertFalse(model.showsHints)
            onMain { model.lock() }
            settle()
        }
        // It stops there, so the phone never holds a record of how often the app is used.
        assertEquals(11, phone.getSharedPreferences("settings", Application.MODE_PRIVATE).getInt("opens", 0))
    }

    // The question for the second password

    @Test
    fun aWrongPasswordNeverOpensAndTheActionWaits() {
        start(PASSWORD)
        val gate = SecretsGate(model)
        var runs = 0
        onMain { gate.ask { runs++ } }
        onMain { gate.submit(NEW_PASSWORD.bytes) }
        settle()
        assertEquals(LockProblem.WrongPassword(3), gate.problem)
        assertTrue(gate.isAsking)
        assertEquals(0, runs)
        assertTrue(open.secretsLocked)
        assertNull(open.faces.single().expiry)
        assertNull(secrets())

        onMain { gate.submit(PASSWORD.bytes) }
        settle()
        assertEquals(1, runs)
        assertFalse(gate.isAsking)
        assertFalse(open.secretsLocked)
        assertEquals(phone.entry.secrets.expiry, open.faces.single().expiry)
        assertEquals(phone.entry.secrets.number, secrets()?.number)
        assertCanSave(PIN, PASSWORD)
    }

    @Test
    fun cancellingTheQuestionCancelsTheAction() {
        start(PASSWORD)
        val gate = SecretsGate(model)
        var runs = 0
        onMain {
            gate.ask { runs++ }
            gate.submit(PASSWORD.bytes)
            gate.cancel()
        }
        settle()
        assertEquals(0, runs)
        onMain { gate.submit(PASSWORD.bytes) }
        settle()
        assertEquals(0, runs)
    }

    @Test
    fun askingTwiceRunsOneAction() {
        start(PASSWORD)
        val gate = SecretsGate(model)
        val runs = mutableListOf<String>()
        onMain {
            gate.ask { runs += "first" }
            gate.ask { runs += "second" }
            gate.submit(PASSWORD.bytes)
            gate.submit(PASSWORD.bytes)
        }
        settle()
        assertEquals(listOf("second"), runs)
    }

    @Test
    fun aRunningWaitIsShownWhenTheQuestionOpens() {
        start(PASSWORD)
        for (left in listOf(3, 2, 1)) assertEquals(LockProblem.WrongPassword(left), openSecrets(NEW_PASSWORD))
        assertIs<LockProblem.MustWait>(openSecrets(NEW_PASSWORD))
        assertIs<LockProblem.MustWait>(openSecrets(PASSWORD))
        assertTrue(open.secretsLocked)
        // Neither locking the app nor the right PIN shortens it.
        onMain { model.lock() }
        unlock(PIN)
        val gate = SecretsGate(model)
        onMain { gate.ask {} }
        assertIs<LockProblem.MustWait>(gate.problem)
        assertNull(model.pinWait())
    }

    @Test
    fun lockingDuringTheCheckOpensNothing() {
        start(PASSWORD)
        val gate = SecretsGate(model)
        var runs = 0
        onMain {
            gate.ask { runs++ }
            gate.submit(PASSWORD.bytes)
            model.lock()
        }
        assertIs<AppState.Locked>(model.state)
        settle()
        assertIs<AppState.Locked>(model.state)
        assertEquals(0, runs)
        assertNull(secrets())
        unlock(PIN)
        assertTrue(open.secretsLocked)
    }

    // Changing secrets

    @Test
    fun aNewPinKeepsTheSecondPasswordAndTheCards() {
        start(PASSWORD)
        val typed = listOf(PIN, PASSWORD, NEW_PIN).map { it.bytes }
        assertNull(resultOf { model.changePin(typed[0], typed[1], typed[2], it) })
        assertTrue(typed.all { bytes -> bytes.all { it == 0.toByte() } })
        assertTrue(open.hasSecondPassword)
        assertEquals(phone.entry.secrets.number, secrets()?.number)
        assertCanSave(NEW_PIN, PASSWORD)

        onMain { model.lock() }
        unlock(PIN)
        assertEquals(AppState.Locked(LockProblem.WrongPin(3)), model.state)
        unlock(NEW_PIN)
        assertTrue(open.secretsLocked)
        assertNull(secrets())
        assertNull(openSecrets(PASSWORD))
        assertEquals(phone.entry.secrets.number, secrets()?.number)
    }

    @Test
    fun theSecondPasswordIsTurnedOnChangedAndTurnedOff() {
        start(null)
        assertNull(resultOf { model.changePassword(PIN.bytes, null, PASSWORD.bytes, it) })
        assertTrue(open.hasSecondPassword)
        onMain { model.lock() }
        unlock(PIN)
        assertTrue(open.secretsLocked)

        assertNull(resultOf { model.changePassword(PIN.bytes, PASSWORD.bytes, NEW_PASSWORD.bytes, it) })
        onMain { model.lock() }
        unlock(PIN)
        assertEquals(LockProblem.WrongPassword(3), openSecrets(PASSWORD))
        assertNull(openSecrets(NEW_PASSWORD))

        assertNull(resultOf { model.changePassword(PIN.bytes, NEW_PASSWORD.bytes, null, it) })
        assertFalse(open.hasSecondPassword)
        onMain { model.lock() }
        unlock(PIN)
        assertFalse(open.secretsLocked)
        assertCanSave(PIN, null)
    }

    @Test
    fun aChangeNeedsThePinAndThePassword() {
        start(PASSWORD)
        assertNull(openSecrets(PASSWORD))
        val before = phone.store.read()
        assertEquals(LockProblem.WrongPin(3), resultOf { model.changePin(NEW_PIN.bytes, PASSWORD.bytes, NEW_PIN.bytes, it) })
        val wrong = resultOf { model.changePassword(PIN.bytes, NEW_PASSWORD.bytes, null, it) }
        assertEquals(LockProblem.WrongPassword(3), wrong)
        assertContentEquals(before, phone.store.read())
        assertEquals(LockProblem.WrongPin(3), resultOf { model.checkPin(NEW_PIN.bytes, it) })
        assertNull(resultOf { model.checkPin(PIN.bytes, it) })
    }

    /** The app is left while the vault is being locked with the new PIN. The job finishes, and wipes the keys after it. */
    @Test
    fun lockingInTheMiddleOfAChangeIsSafe() {
        start(PASSWORD)
        var told = false
        onMain {
            model.changePin(PIN.bytes, PASSWORD.bytes, NEW_PIN.bytes) { told = true }
            model.lock()
        }
        assertIs<AppState.Locked>(model.state)
        settle()
        assertIs<AppState.Locked>(model.state)
        assertFalse(told)
        assertNull(secrets())
        assertOpensAll(NEW_PIN, PASSWORD)
        assertIs<UnlockResult.WrongPin>(phone.store.unlock(PIN.bytes))
    }

    @Test
    fun aChangeThatCannotBeSavedChangesNothing() {
        start(PASSWORD)
        val problem = phone.withFailingSave("vault") {
            resultOf { model.changePin(PIN.bytes, PASSWORD.bytes, NEW_PIN.bytes, it) }
        }
        assertEquals(LockProblem.NotSaved, problem)
        assertTrue(open.hasSecondPassword)
        assertOpensAll(PIN, PASSWORD)
        // The open app still works with the old vault.
        assertNull(openSecrets(PASSWORD))
        assertCanSave(PIN, PASSWORD)
    }

    // The recovery code

    @Test
    fun theRecoveryCodeNeedsBothSecrets() {
        start(PASSWORD)
        assertNull(openSecrets(PASSWORD))
        fun show(pin: String, password: String): Pair<RecoveryCode?, LockProblem?> {
            var shown: RecoveryCode? = null
            val problem = resultOf { onResult ->
                model.showRecoveryCode(pin.bytes, password.bytes) { code, problem ->
                    shown = code
                    onResult(problem)
                }
            }
            return shown to problem
        }
        assertEquals(null to LockProblem.WrongPin(3), show(NEW_PIN, PASSWORD))
        assertEquals(null to LockProblem.WrongPassword(3), show(PIN, NEW_PASSWORD))
        val (code, problem) = show(PIN, PASSWORD)
        assertNull(problem)
        assertTrue(assertNotNull(code).sameAs(phone.code))
        assertCanSave(PIN, PASSWORD)
    }

    @Test
    fun theRecoveryCodeIsTheWayBackFromAForgottenPassword() {
        startLocked(PASSWORD)
        onMain { model.openWithRecoveryCode(phone.code) }
        settle()
        assertEquals(AppState.NeedsNewPin, model.state)
        assertOpensAll(PIN, PASSWORD) // Nothing has changed until there is a new PIN.
        onMain { model.setNewPin(NEW_PIN.bytes) }
        settle()
        assertFalse(open.hasSecondPassword)
        assertFalse(open.secretsLocked)
        assertCanSave(NEW_PIN, null)
        assertIs<UnlockResult.WrongPin>(phone.store.unlock(PIN.bytes))
    }

    // Coming back to the same card

    private fun leaveWith(card: ShownCard?, lock: () -> Unit): Unit = onMain {
        model.shownCard = card
        lock()
        model.shownCard = null // The wallet leaves the screen.
    }

    private fun returnedCard(now: Long) = onMain { listOf(model.takeLeftCard(now)) }.single()

    @Test
    fun aShortAbsenceLeadsBackToTheSameCard() {
        start(null)
        val card = ShownCard(cardId, isTurned = true)
        val minute = 60_000L
        leaveWith(card) { model.lock(now = 100 * minute) }
        onMain { model.lock(now = 101 * minute) } // For example the screen turning off after the idle time.
        unlock(PIN)
        assertEquals(card, returnedCard(now = 104 * minute))
        assertNull(returnedCard(now = 104 * minute), "only once")

        leaveWith(card) { model.lock(now = 100 * minute) }
        unlock(PIN)
        assertNull(returnedCard(now = 105 * minute), "too late")

        leaveWith(card) { model.lockAndForget() }
        unlock(PIN)
        assertNull(returnedCard(now = 0), "the lock button")

        leaveWith(null) { model.lock(now = 100 * minute) }
        unlock(PIN)
        assertNull(returnedCard(now = 100 * minute), "another page")
    }
}
