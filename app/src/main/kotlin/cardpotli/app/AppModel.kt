package cardpotli.app

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cardpotli.app.vault.UnlockResult
import cardpotli.app.vault.VaultStore
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.card.Card
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardSecrets
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.YearMonth

/** What a card in the list shows. */
data class CardFace(val card: Card, val expiry: YearMonth?)

sealed interface LockProblem {
    data class WrongPin(val triesLeft: Int) : LockProblem
    data class MustWait(val untilUptime: Long) : LockProblem
    data object WrongCode : LockProblem
    data object KeyLost : LockProblem
    data object ChipSilent : LockProblem
    data object Damaged : LockProblem
}

sealed interface AppState {
    data object FirstRun : AppState
    data class Locked(val problem: LockProblem? = null) : AppState

    /** Opened with the recovery code. A new PIN is needed before anything else. */
    data object NeedsNewPin : AppState

    /**
     * @param codeToWriteDown set until the user confirms that they have written it down
     * @param secretsLocked the second password is needed before card secrets can be read or saved
     */
    data class Open(
        val faces: List<CardFace>,
        val codeToWriteDown: RecoveryCode? = null,
        val hasSecondPassword: Boolean = false,
        val secretsLocked: Boolean = false,
    ) : AppState
}

/**
 * Holds the opened vault. Every use of the vault runs on one worker, one job at a time. This matters:
 * locking wipes the keys, and wiping them in the middle of a save would destroy the saved cards.
 */
class AppModel(application: Application) : AndroidViewModel(application) {
    private val store = VaultStore(application)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val wiping = CoroutineScope(worker)
    private val preferences = application.getSharedPreferences("settings", Application.MODE_PRIVATE)

    /** Only touched on [worker]. */
    private var vault: Vault? = null

    /** Goes up on every lock, so that work started before it cannot open the app again. */
    private var session = 0

    var state: AppState by mutableStateOf(startState())
        private set
    var isBusy by mutableStateOf(false)
        private set

    @get:StringRes
    var message: Int? by mutableStateOf(null)
        private set

    var look: Look by mutableStateOf(Look.read(preferences))
        private set

    private fun startState(): AppState =
        if (store.exists()) AppState.Locked(store.waitUntil()?.let(LockProblem::MustWait)) else AppState.FirstRun

    fun createVault(pin: ByteArray) = work(pin) {
        check(!store.exists())
        open(Vault.create(pin, RecoveryCode.generate(), store.hardware), save = true)
    }

    fun unlock(pin: ByteArray) = work(pin) {
        when (val result = store.unlock(pin)) {
            is UnlockResult.Opened -> open(result.vault, save = false)
            is UnlockResult.WrongPin -> AppState.Locked(LockProblem.WrongPin(result.triesLeft))
            is UnlockResult.MustWait -> AppState.Locked(LockProblem.MustWait(result.untilUptime))
            UnlockResult.Damaged -> AppState.Locked(LockProblem.Damaged)
        }
    }

    fun openWithRecoveryCode(code: RecoveryCode) = work {
        when (val result = Vault.openWithRecoveryCode(store.read(), code)) {
            is VaultResult.Opened -> {
                vault = result.vault
                AppState.NeedsNewPin
            }

            VaultResult.Failed.WRONG_SECRET -> AppState.Locked(LockProblem.WrongCode)

            VaultResult.Failed.DAMAGED -> AppState.Locked(LockProblem.Damaged)
        }
    }

    fun setNewPin(pin: ByteArray) = work(pin) {
        val old = vault ?: return@work null
        val new = old.rekey(pin, secondPassword = null, store.hardware)
        val opened = open(new, save = true)
        old.close()
        store.resetAttempts()
        opened
    }

    fun confirmCodeWrittenDown() {
        preferences.edit { putBoolean(CODE_CONFIRMED, true) }
        (state as? AppState.Open)?.let { state = it.copy(codeToWriteDown = null) }
    }

    fun save(entry: CardEntry, onSaved: () -> Unit) = change(onSaved) { it.save(entry) }

    fun delete(id: String, onDeleted: () -> Unit) = change(onDeleted) { it.delete(id) }

    fun setPinned(id: String, pinned: Boolean) = change {
        it.arrange(it.cards.map { card -> if (card.id == id) card.copy(pinned = pinned) else card })
    }

    suspend fun secrets(id: String): CardSecrets? = withContext(worker) { vault?.secrets(id) }

    /** The saved card with the same number, if there is one. */
    suspend fun findByNumber(number: String, exceptId: String): Card? = withContext(worker) {
        vault?.run { cards.firstOrNull { it.id != exceptId && it.lastFour == number.takeLast(4) && secrets(it.id)?.number == number } }
    }

    fun changeLook(new: Look) {
        look = new
        new.save(preferences)
    }

    fun clearMessage() {
        message = null
    }

    fun lock() {
        session++
        if (state !is AppState.Locked) state = startState()
        message = null
        // Runs after any job in progress, never in the middle of one, and even if the app is closing.
        wiping.launch {
            vault?.close()
            vault = null
        }
    }

    private fun change(onDone: () -> Unit = {}, edit: (Vault) -> Vault) = work(onDone = onDone) {
        val old = vault ?: return@work null
        open(edit(old), save = true)
    }

    private fun open(opened: Vault, save: Boolean): AppState {
        if (save) store.write(opened)
        vault = opened
        val faces = opened.cards.map { CardFace(it, opened.secrets(it.id)?.expiry) }
        // sortedBy keeps the order of cards that compare as equal.
        return AppState.Open(
            faces = faces.sortedBy { !it.card.pinned },
            codeToWriteDown = if (preferences.getBoolean(CODE_CONFIRMED, false)) null else opened.recoveryCode(),
            hasSecondPassword = opened.hasSecondPassword,
            secretsLocked = !opened.canReadSecrets,
        )
    }

    /** Runs [job] on the worker and shows the state it returns. [secret] is wiped afterwards. */
    private fun work(secret: ByteArray? = null, onDone: () -> Unit = {}, job: () -> AppState?) {
        if (isBusy) return
        isBusy = true
        message = null
        val startedIn = session
        viewModelScope.launch {
            var problem: Int? = null
            val next = withContext(worker) {
                try {
                    job()
                } catch (_: IOException) {
                    problem = R.string.error_storage
                    null
                } catch (e: HardwareKeyException) {
                    if (store.exists() && vault == null) {
                        AppState.Locked(if (e.lost) LockProblem.KeyLost else LockProblem.ChipSilent)
                    } else {
                        problem = R.string.error_chip
                        null
                    }
                } finally {
                    secret?.fill(0)
                }
            }
            isBusy = false
            if (startedIn != session) {
                state = startState()
            } else {
                message = problem
                if (next != null) {
                    state = next
                    onDone()
                }
            }
        }
    }

    private companion object {
        const val CODE_CONFIRMED = "code_confirmed"
    }
}
