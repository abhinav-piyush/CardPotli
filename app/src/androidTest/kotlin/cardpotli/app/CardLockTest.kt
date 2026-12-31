package cardpotli.app

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.app.TestPhone.Companion.NEW_PIN
import cardpotli.app.TestPhone.Companion.PASSWORD
import cardpotli.app.TestPhone.Companion.PIN
import cardpotli.app.vault.UnlockResult
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardLock
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.OpenedCard
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A card with its own PIN or password, and the user's own categories, through the app's model and storage. */
@RunWith(AndroidJUnit4::class)
class CardLockTest {
    private val phone = TestPhone()
    private val id = phone.entry.card.id
    private val tries = File(phone.folder, "attempts-card-$id")
    private lateinit var model: AppModel

    private val open get() = assertIs<AppState.Open>(model.state)
    private val face get() = open.faces.single()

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

    private fun settle() {
        val end = System.currentTimeMillis() + 60_000
        while (onMain { model.isBusy }) {
            check(System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
        secrets()
    }

    private fun secrets() = runBlocking { model.secrets(id) }

    private fun start(password: String? = null) {
        phone.createVault(password)
        model = onMain {
            AppModel(object : Application() {
                init {
                    attachBaseContext(phone)
                }
            })
        }
        unlock()
    }

    private fun unlock(pin: String = PIN) {
        onMain { model.unlock(pin.bytes) }
        settle()
    }

    private fun lockAgain() {
        onMain { model.lock() }
        unlock()
    }

    private fun setLock(lock: CardLock?, secret: String?, opened: OpenedCard? = null) {
        val typed = secret?.bytes
        var isDone = false
        onMain { model.changeCardLock(id, opened, lock, typed) { isDone = true } }
        settle()
        assertTrue(isDone)
        assertTrue(typed == null || typed.all { it == 0.toByte() })
    }

    private fun openCard(secret: String): Pair<OpenedCard?, LockProblem?> {
        val results = mutableListOf<Pair<OpenedCard?, LockProblem?>>()
        onMain { model.openCard(id, secret.bytes) { card, problem -> results += card to problem } }
        settle()
        return results.single()
    }

    @Test
    fun aLockedCardNeedsItsOwnPinEveryTime() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        assertEquals(CardLock.PIN, face.card.lock)
        assertNull(face.expiry)
        assertNull(secrets())

        assertEquals(null to LockProblem.WrongPin(3), openCard(PIN))
        assertTrue(tries.exists())
        val (card, problem) = openCard(NEW_PIN)
        assertNull(problem)
        assertEquals(phone.entry.secrets.number, assertNotNull(card).secrets.number)
        assertFalse(tries.exists())
        assertNull(secrets(), "opening it once must not leave it open")

        lockAgain()
        assertEquals(CardLock.PIN, face.card.lock)
        assertNull(secrets())
        assertNotNull(openCard(NEW_PIN).first)
    }

    @Test
    fun wrongTriesAreCountedAcrossRestartsAndNotForTheApp() {
        start()
        setLock(CardLock.PASSWORD, PASSWORD)
        for (left in listOf(3, 2, 1)) assertEquals(LockProblem.WrongPassword(left), openCard("tea4twa").second)
        assertIs<LockProblem.MustWait>(openCard("tea4twa").second)
        lockAgain()
        assertNull(model.pinWait())
        assertIs<LockProblem.MustWait>(runBlocking { model.cardWait(id) })
        assertEquals(null, openCard(PASSWORD).first, "the right password must wait as well")
    }

    @Test
    fun aLockedCardIsEditedWithItsKeyAndStaysLocked() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        val opened = assertNotNull(openCard(NEW_PIN).first)
        val changed = CardSecrets(opened.secrets.number, null, null, "", "new notes")
        onMain { model.save(CardEntry(face.card.copy(bank = "Other Bank"), changed), opened.key) {} }
        settle()
        assertEquals("Other Bank" to CardLock.PIN, face.card.bank to face.card.lock)
        assertNull(secrets())
        lockAgain()
        assertEquals("new notes", openCard(NEW_PIN).first?.secrets?.notes)
    }

    @Test
    fun theLockIsChangedAndRemoved() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        setLock(CardLock.PASSWORD, PASSWORD, assertNotNull(openCard(NEW_PIN).first))
        assertEquals(CardLock.PASSWORD, face.card.lock)
        assertEquals(LockProblem.WrongPassword(3), openCard(NEW_PIN).second)
        setLock(null, null, assertNotNull(openCard(PASSWORD).first))
        assertNull(face.card.lock)
        assertEquals(phone.entry.secrets.expiry, face.expiry)
        assertEquals(phone.entry.secrets.number, secrets()?.number)
        assertFalse(tries.exists())
        lockAgain()
        assertNotNull(secrets())
    }

    @Test
    fun aLockedCardThatWasNotOpenedCannotLoseItsLock() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        val before = phone.store.read()
        onMain { model.changeCardLock(id, null, null, null) {} }
        settle()
        assertContentEquals(before, phone.store.read())
        assertEquals(CardLock.PIN, face.card.lock)
    }

    @Test
    fun theKeyOfAnOpenedCardIsWipedWhenTheAppLocks() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        val opened = assertNotNull(openCard(NEW_PIN).first)
        lockAgain()
        val vault = assertIs<UnlockResult.Opened>(phone.store.unlock(PIN.bytes)).vault
        val failure = runCatching { vault.save(CardEntry(face.card, opened.secrets), opened.key) }.exceptionOrNull()
        assertIs<IllegalStateException>(failure)
    }

    @Test
    fun aDeletedCardLeavesNoCounterBehind() {
        start()
        setLock(CardLock.PIN, NEW_PIN)
        openCard(PIN)
        assertTrue(tries.exists())
        onMain { model.delete(id) {} }
        settle()
        assertTrue(open.faces.isEmpty())
        assertFalse(tries.exists())
    }

    @Test
    fun theSecondPasswordComesBeforeTheCardsOwnLock() {
        start(PASSWORD)
        onMain { model.openSecrets(PASSWORD.bytes) {} }
        settle()
        setLock(CardLock.PIN, NEW_PIN)
        lockAgain()
        assertTrue(open.secretsLocked)
        assertEquals(CardLock.PIN, face.card.lock)
        onMain { model.openSecrets(PASSWORD.bytes) {} }
        settle()
        assertNull(secrets())
        assertNotNull(openCard(NEW_PIN).first)
    }

    @Test
    fun ownCategoriesAreMadeRenamedAndDeleted() {
        start()
        val home = face.card.category
        fun change(action: () -> Unit) {
            onMain(action)
            settle()
        }
        change { model.saveCategory(null, "Rent", emptySet()) {} }
        lockAgain()
        assertEquals(listOf("Rent") to home, open.categories to face.card.category)
        change { model.saveCategory("Rent", "Flat", setOf(id)) {} }
        assertEquals(listOf("Flat") to "Flat", open.categories to face.card.category)
        change { model.saveCategory("Flat", "Flat", emptySet()) {} }
        assertEquals(listOf("Flat") to "Other", open.categories to face.card.category)
        change { model.saveCategory("Travel", "Travel", setOf(id)) {} }
        assertEquals(listOf("Flat") to "Travel", open.categories to face.card.category, "a built-in category is not the user's own")
        change { model.saveCategory("Flat", "Flat", setOf(id)) {} }
        change { model.deleteCategory("Flat") {} }
        lockAgain()
        assertEquals(emptyList<String>() to "Other", open.categories to face.card.category)
        assertEquals(phone.entry.secrets.number, secrets()?.number)
    }
}
