package cardpotli.app

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cardpotli.app.vault.UnlockResult
import cardpotli.app.vault.VaultStore
import cardpotli.app.vault.replaceDamaged
import cardpotli.core.backup.BackupContent
import cardpotli.core.backup.BackupFile
import cardpotli.core.backup.BackupResult
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.backup.hasRoomFor
import cardpotli.core.backup.missingFrom
import cardpotli.core.backup.problemWithoutCode
import cardpotli.core.backup.restore
import cardpotli.core.backup.toBackup
import cardpotli.core.card.Card
import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardKey
import cardpotli.core.card.CardLock
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.OpenedCard
import cardpotli.core.vault.HardwareKeyException
import cardpotli.core.vault.Vault
import cardpotli.core.vault.VaultResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What a card in the list shows. [expiry] is null as well if it cannot be read without the card's own lock. */
data class CardFace(val card: Card, val expiry: YearMonth?)

sealed interface LockProblem {
    data class WrongPin(val triesLeft: Int) : LockProblem
    data class WrongPassword(val triesLeft: Int) : LockProblem
    data class MustWait(val untilUptime: Long) : LockProblem
    data object WrongCode : LockProblem
    data object KeyLost : LockProblem
    data object ChipSilent : LockProblem
    data object Damaged : LockProblem
    data object NotSaved : LockProblem
}

sealed interface AppState {
    data object FirstRun : AppState
    data class Locked(val problem: LockProblem? = null) : AppState

    /** Opened with the recovery code. A new PIN is needed before anything else. */
    data object NeedsNewPin : AppState

    /**
     * @param codeToWriteDown set until the user confirms that they have written it down
     * @param secretsLocked the second password is needed before card secrets can be read or saved
     * @param categories those that the user made, with or without cards
     */
    data class Open(
        val faces: List<CardFace>,
        val codeToWriteDown: RecoveryCode? = null,
        val hasSecondPassword: Boolean = false,
        val secretsLocked: Boolean = false,
        val categories: List<String> = emptyList(),
    ) : AppState
}

/** A card at the front of the wallet, and whether its back is up. */
data class ShownCard(val id: String, val isTurned: Boolean)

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

    /** Keys of cards with their own lock that were opened since the last lock. Only touched on [worker]. */
    private val cardKeys = mutableListOf<CardKey>()

    /** Goes up on every lock, so that work started before it cannot open the app again. */
    private var session = 0

    var state: AppState by mutableStateOf(startState())
        private set
    var isBusy by mutableStateOf(false)
        private set

    @get:StringRes
    var message: Int? by mutableStateOf(null)
        private set

    /** The card at the front of the wallet, while the wallet is on the screen. */
    var shownCard: ShownCard? = null

    /** The card that was in front when the app locked. Only in memory. */
    private var leftCard: ShownCard? = null
    private var leftAt = 0L

    var look: Look by mutableStateOf(Look.read(preferences))
        private set

    /** The file picker that the screen should open now. */
    var picker: FilePicker? by mutableStateOf(null)
        private set
    var isSavingBackup by mutableStateOf(false)
        private set
    var restore: Restore? by mutableStateOf(null)
        private set
    var notices: List<BackupNotice> by mutableStateOf(emptyList())
        private set

    private val documents = BackupDocuments(application.contentResolver)
    private var isPicking = false

    /** Both files are encrypted, so they may wait here while the app is locked. */
    private var newBackup: NewBackup? = null
    private var pickedFile: ByteArray? = null
    private var pickedAt = 0L
    private var reading: Job? = null

    /** Only touched on [worker]. */
    private var openedBackup: OpenedBackup? = null
    private var changes = 0

    private fun startState(): AppState =
        if (store.exists()) AppState.Locked(store.waitUntil()?.let(LockProblem::MustWait)) else AppState.FirstRun

    fun createVault(pin: ByteArray) = work(pin) {
        check(!store.exists())
        open(Vault.create(pin, RecoveryCode.generate(), store.hardware), save = true)
    }

    fun unlock(pin: ByteArray) = work(pin) {
        when (val result = store.unlock(pin)) {
            is UnlockResult.Opened -> open(result.vault, save = false)
            else -> AppState.Locked(result.problem())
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
        val new = store.replaceSecrets(old, pin, password = null)
        open(new, save = false).also { old.close() }
    }

    /** The wait after too many wrong PINs, if there is one. */
    fun pinWait(): LockProblem? = store.waitUntil()?.let(LockProblem::MustWait)

    /** The wait after too many wrong second passwords, if there is one. */
    fun passwordWait(): LockProblem? = store.passwordWaitUntil()?.let(LockProblem::MustWait)

    /** Checks the PIN again while the app is open. [onResult] gets the problem, or null if the PIN is right. */
    fun checkPin(pin: ByteArray, onResult: (LockProblem?) -> Unit) = ask(pin, onResult = onResult) {
        store.unlock(pin).also { (it as? UnlockResult.Opened)?.vault?.close() }
    }

    /** Opens the card secrets until the app locks. */
    fun openSecrets(password: ByteArray, onResult: (LockProblem?) -> Unit) = ask(password, onResult = onResult) { old ->
        store.openSecrets(old, password).also {
            if (it is UnlockResult.Opened) {
                vault = it.vault
                old.closeSecrets()
            }
        }
    }

    /** The wait after too many wrong tries on the lock of one card, if there is one. */
    suspend fun cardWait(id: String): LockProblem? =
        withContext(worker) { vault?.let { store.cardWaitUntil(it, id) } }?.let(LockProblem::MustWait)

    /** Opens a card that has its own lock. [onResult] gets the card, or what went wrong. */
    fun openCard(id: String, secret: ByteArray, onResult: (OpenedCard?, LockProblem?) -> Unit) {
        var opened: OpenedCard? = null
        ask(secret, onResult = { onResult(opened, it) }) { vault ->
            store.openCard(vault, id, secret) {
                opened = it
                cardKeys += it.key
            }
        }
    }

    /**
     * Gives a card its own lock, changes it, or removes it if [lock] is null. A card that is locked now must come as
     * [opened]. The [secret] is wiped.
     */
    fun changeCardLock(id: String, opened: OpenedCard?, lock: CardLock?, secret: ByteArray?, onDone: () -> Unit) = work(secret, onDone) {
        val old = vault ?: return@work null
        val entry = CardEntry(old.cards.first { it.id == id }, opened?.secrets ?: old.secrets(id) ?: return@work null)
        val new = if (lock == null || secret == null) {
            old.save(entry)
        } else {
            val key = CardKey.create(lock, secret)
            // A lock that nobody can open would cost the user the card, so it is tried before it is saved.
            old.save(entry, key).also {
                key.wipe()
                check(secret.any { byte -> byte != 0.toByte() } && it.openCard(id, secret)?.also { card -> card.key.wipe() } != null)
            }
        }
        cardsChanged()
        open(new, save = true)
    }

    /** Hands over the recovery code if the PIN and the second password, if there is one, are right. */
    fun showRecoveryCode(pin: ByteArray, password: ByteArray?, onResult: (RecoveryCode?, LockProblem?) -> Unit) {
        var code: RecoveryCode? = null
        ask(pin, password, onResult = { onResult(code, it) }) {
            store.unlockAll(pin, password).also {
                if (it is UnlockResult.Opened) {
                    code = it.vault.recoveryCode()
                    it.vault.close()
                }
            }
        }
    }

    /** The second password, if there is one, stays as it is. */
    fun changePin(pin: ByteArray, password: ByteArray?, newPin: ByteArray, onResult: (LockProblem?) -> Unit) =
        changeSecrets(pin, password, newPin, password, onResult)

    /** Turns the second password on, changes it, or turns it off if [newPassword] is null. */
    fun changePassword(pin: ByteArray, password: ByteArray?, newPassword: ByteArray?, onResult: (LockProblem?) -> Unit) =
        changeSecrets(pin, password, pin, newPassword, onResult)

    private fun changeSecrets(
        pin: ByteArray,
        password: ByteArray?,
        newPin: ByteArray,
        newPassword: ByteArray?,
        onResult: (LockProblem?) -> Unit,
    ) = ask(pin, password, newPin, newPassword, onResult = onResult) { old ->
        store.changeSecrets(pin, password, newPin, newPassword).also {
            if (it is UnlockResult.Opened) {
                vault = it.vault
                old.close()
            }
        }
    }

    /**
     * For secrets that are typed while the app is open. A problem goes back to the screen that asked and does not lock
     * the app. If the app was locked meanwhile, [job] still finishes, but [onResult] is not called.
     *
     * The [typed] arrays belong to this class from now on and are wiped, so a screen must hand over copies of what it
     * still needs. It must never wipe them itself: a vault that is locked with a wiped PIN does not open again.
     */
    private fun ask(vararg typed: ByteArray?, onResult: (LockProblem?) -> Unit, job: (Vault) -> UnlockResult) {
        fun wipe() = typed.forEach { it?.fill(0) }
        if (isBusy) return wipe()
        var problem: LockProblem? = null
        work(onDone = { onResult(problem) }) {
            try {
                problem = job(vault ?: return@work null).problem()
            } catch (_: IOException) {
                problem = LockProblem.NotSaved
            } catch (e: HardwareKeyException) {
                problem = if (e.lost) LockProblem.KeyLost else LockProblem.ChipSilent
            } finally {
                wipe()
            }
            vault?.let { open(it, save = false) }
        }
    }

    private fun UnlockResult.problem(): LockProblem? = when (this) {
        is UnlockResult.Opened -> null
        is UnlockResult.WrongPin -> LockProblem.WrongPin(triesLeft)
        is UnlockResult.WrongPassword -> LockProblem.WrongPassword(triesLeft)
        is UnlockResult.MustWait -> LockProblem.MustWait(untilUptime)
        UnlockResult.Damaged -> LockProblem.Damaged
    }

    fun confirmCodeWrittenDown() {
        preferences.edit { putBoolean(CODE_CONFIRMED, true) }
        (state as? AppState.Open)?.let { state = it.copy(codeToWriteDown = null) }
    }

    /** [key] keeps the own lock of a card that was opened with it. */
    fun save(entry: CardEntry, key: CardKey? = null, onSaved: () -> Unit) = change(onSaved) { it.save(entry, key).also { cardsChanged() } }

    /**
     * Makes a category with the cards in [members], or changes the one called [old]. Cards that leave it go to Other.
     * [name] must come from [CardCategories.named].
     */
    fun saveCategory(old: String?, name: String, members: Set<String>, onSaved: () -> Unit) = change(onSaved) { vault ->
        val cards = vault.cards.map {
            when {
                it.id in members -> it.copy(category = name)
                it.category == old -> it.copy(category = CardCategories.OTHER)
                else -> it
            }
        }
        val others = vault.categories.filterNot { it == old || it == name }
        vault.arrange(cards).withCategories(if (name in CardCategories.BUILT_IN) others else others + name).also { cardsChanged() }
    }

    /** Its cards go to Other. */
    fun deleteCategory(name: String, onDeleted: () -> Unit) = change(onDeleted) { vault ->
        val cards = vault.cards.map { if (it.category == name) it.copy(category = CardCategories.OTHER) else it }
        vault.arrange(cards).withCategories(vault.categories - name).also { cardsChanged() }
    }

    fun delete(id: String, onDeleted: () -> Unit) = change(onDeleted) { it.delete(id).also { cardsChanged() } }

    fun setPinned(id: String, pinned: Boolean) = change {
        it.arrange(it.cards.map { card -> if (card.id == id) card.copy(pinned = pinned) else card })
    }

    /** Null while the second password is needed, for a card with its own lock, and for one that was just deleted. */
    suspend fun secrets(id: String): CardSecrets? =
        withContext(worker) { vault?.run { if (cards.any { it.id == id }) secrets(id) else null } }

    /** The saved card with the same number, if there is one. The number of a locked card can only be compared in part. */
    suspend fun findByNumber(number: String, exceptId: String): Card? = withContext(worker) {
        vault?.run {
            cards.firstOrNull {
                val isSame = if (it.lock == null) secrets(it.id)?.number == number else it.network == CardNetwork.detect(number)
                it.id != exceptId && it.lastFour == number.takeLast(4) && isSame
            }
        }
    }

    val lastBackup: LocalDate? get() = preferences.getString(BACKUP_DATE, null)?.let(LocalDate::parse)
    val changedSinceBackup: Boolean get() = preferences.getBoolean(BACKUP_OUTDATED, false)
    val backupCoverage: BackupCoverage
        get() = when {
            lastBackup == null -> BackupCoverage.NONE
            changedSinceBackup -> BackupCoverage.OUTDATED
            else -> BackupCoverage.CURRENT
        }

    /** What the wallet with this many [cards] says about the backup, or null if there is nothing to say. */
    @StringRes
    fun backupHint(cards: Int): Int? = when {
        // Compose watches this value, so the wallet looks again as soon as the backup is done.
        isSavingBackup -> null

        backupCoverage == BackupCoverage.OUTDATED -> R.string.backup_changed

        backupCoverage == BackupCoverage.NONE && cards >= CARDS_WORTH_A_BACKUP -> R.string.backup_none

        else -> null
    }

    /** Encrypts first and asks for a place afterwards, because the file picker locks the app. */
    fun makeBackup() {
        if (isPicking || isSavingBackup) return
        var made: NewBackup? = null
        work(onDone = {
            newBackup = made
            if (made == null) show(BackupNotice.NOT_MADE) else openPicker(FilePicker.NEW)
        }) {
            val open = vault?.takeIf { it.canReadSecrets } ?: return@work null
            made = open.toBackup(Instant.now())?.let { NewBackup(it, LocalDate.now(), changes) }
            state
        }
    }

    fun pickBackup() {
        if (!isPicking) openPicker(FilePicker.EXISTING)
    }

    private fun openPicker(which: FilePicker) {
        isPicking = true
        picker = which
    }

    /** From here on the app may lock. */
    fun pickerOpened() {
        picker = null
    }

    fun pickerMissing() {
        isPicking = false
        newBackup = null
        show(BackupNotice.NO_PICKER)
    }

    /** The place for a new backup, or null if the user cancelled. */
    fun saveBackup(place: Uri?) {
        isPicking = false
        val backup = newBackup
        newBackup = null
        if (place == null || isSavingBackup) return
        if (backup == null) {
            // Android ended the app while the picker was open, and the backup went with it.
            show(BackupNotice.INTERRUPTED)
            viewModelScope.launch { documents.deleteIfEmpty(place) }
            return
        }
        isSavingBackup = true
        viewModelScope.launch {
            val result = documents.save(place, backup.file)
            if (result == SaveResult.SAVED) withContext(worker) { rememberBackup(backup.date, outdated = changes != backup.changes) }
            isSavingBackup = false
            show(
                when (result) {
                    SaveResult.SAVED -> if (place.isOnThisPhone) BackupNotice.SAVED_HERE else BackupNotice.SAVED
                    SaveResult.FAILED -> BackupNotice.NOT_SAVED
                    SaveResult.TOO_SLOW -> BackupNotice.TOO_SLOW
                },
            )
        }
    }

    /** The file to restore from, or null if the user cancelled. */
    fun readBackup(place: Uri?) {
        isPicking = false
        if (place == null) return
        endRestore()
        restore = Restore.Reading
        pickedAt = SystemClock.elapsedRealtime()
        reading = viewModelScope.launch {
            val file = documents.read(place)
            val problem = if (file == null) BackupNotice.UNREADABLE else BackupFile.problemWithoutCode(file)?.let(BackupNotice::of)
            if (problem != null) return@launch failRestore(problem)
            pickedFile = file
            restore = Restore.NeedsCode()
        }
    }

    /** Opens the picked file with [code], or with this vault's own code if there is none. */
    fun openBackup(code: RecoveryCode? = null) {
        val file = pickedFile ?: return
        val step = restore as? Restore.NeedsCode ?: return
        var next: Restore? = null
        var problem: BackupNotice? = null
        work(onDone = {
            val failure = problem
            when {
                restore !== step -> Unit
                failure != null -> failRestore(failure)
                next != null -> restore = next
                code == null -> restore = Restore.NeedsCode(ownCodeTried = true)
                else -> step.isWrong = true
            }
        }) {
            if (vault?.canReadSecrets == false) return@work null // Without them, known cards would look new.
            val used = code ?: vault?.recoveryCode() ?: return@work null
            when (val result = BackupFile.open(file, used)) {
                is BackupResult.Failed -> problem = BackupNotice.of(result)

                is BackupResult.Opened -> {
                    val content = BackupContent.decodeOrNull(result.payload)
                    val isNewer = BackupContent.needsNewerApp(result.payload)
                    result.payload.fill(0)
                    when {
                        isNewer -> problem = BackupNotice.of(BackupResult.Failed.NEWER_VERSION)

                        content == null -> problem = BackupNotice.DAMAGED

                        content.entries.isEmpty() -> problem = BackupNotice.EMPTY

                        else -> {
                            openedBackup = OpenedBackup(content, used)
                            val new = vault?.missingFrom(content) ?: content.entries
                            next = Restore.Found(content.date, content.entries.size, new.size, vault?.hasRoomFor(new) ?: true)
                        }
                    }
                }
            }
            state
        }
    }

    /** Adds the cards of the opened backup that are not here yet, in one save. */
    fun addFromBackup() {
        var done: Restore? = null
        work(onDone = {
            endRestore()
            restore = done
        }) {
            val old = vault ?: return@work null
            val content = openedBackup?.content ?: return@work null
            val new = old.restore(content)
            done = Restore.Done(new.cards.size - old.cards.size, content.entries.size - (new.cards.size - old.cards.size))
            cardsChanged()
            open(new, save = true)
        }
    }

    /** Makes the opened backup the vault of this phone. Its code stays the recovery code. */
    fun restoreVault(pin: ByteArray) = work(pin, onDone = { if (state is AppState.Open) endRestore() else closeBackup() }) {
        val backup = openedBackup ?: return@work null
        if (store.exists()) {
            if ((state as? AppState.Locked)?.problem != LockProblem.Damaged) return@work startState()
            // Never replace cards that can still be opened. Reading the file may have failed only once.
            val old = Vault.openWithRecoveryCode(store.read(), backup.code)
            if (old is VaultResult.Opened) {
                vault = old.vault
                return@work AppState.NeedsNewPin
            }
        }
        val new = Vault.create(pin, backup.code, store.hardware, backup.content.entries, categories = backup.content.categories)
        if (store.exists()) store.replaceDamaged(getApplication<Application>().noBackupFilesDir, new) else store.write(new)
        store.resetTries()
        // Only now, because a code that was never written down must not count as written down.
        preferences.edit { putBoolean(CODE_CONFIRMED, true) }
        rememberBackup(backup.content.date, outdated = false)
        open(new, save = false)
    }

    /** Drops the picked file and everything read from it. */
    fun endRestore() {
        reading?.cancel()
        restore = null
        pickedFile = null
        wiping.launch { openedBackup = null }
    }

    /** A file that was picked and then forgotten must not come back days later. */
    fun dropOldRestore(now: Long = SystemClock.elapsedRealtime()) {
        if (restore != null && now - pickedAt > KEEP_PICKED_FILE_MS) endRestore()
    }

    fun clearNotice() {
        notices = notices.drop(1)
    }

    private fun failRestore(problem: BackupNotice) {
        endRestore()
        show(problem)
    }

    private fun show(notice: BackupNotice) {
        notices = notices + notice
    }

    /** Runs before the save, so that a card can never be missing from a backup that is called complete. */
    private fun cardsChanged() {
        changes++
        preferences.edit(commit = true) { putBoolean(BACKUP_OUTDATED, true) }
    }

    private fun rememberBackup(date: LocalDate, outdated: Boolean) = preferences.edit {
        putString(BACKUP_DATE, date.toString())
        putBoolean(BACKUP_OUTDATED, outdated)
    }

    /** Only encrypted files stay: the new backup while the picker is open, and the picked one. */
    private fun lockBackup() {
        if (picker != null) {
            picker = null
            isPicking = false
            newBackup = null
        }
        when (restore) {
            null, Restore.Reading -> Unit
            is Restore.Done -> endRestore()
            is Restore.NeedsCode, is Restore.Found -> closeBackup()
        }
    }

    /** Forgets the code and the cards. The picked file can be opened again. */
    private fun closeBackup() {
        restore = Restore.NeedsCode()
        wiping.launch { openedBackup = null }
    }

    /** The date comes from a file that anyone may have made. */
    private val BackupContent.date: LocalDate
        get() = createdAt.coerceIn(Instant.EPOCH, Instant.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    fun changeLook(new: Look) {
        look = new
        new.save(preferences)
    }

    fun clearMessage() {
        message = null
    }

    /** The card to start with after unlocking, if the app was left only a moment ago. */
    fun takeLeftCard(now: Long = SystemClock.elapsedRealtime()): ShownCard? =
        leftCard?.takeIf { now - leftAt < RETURN_WITHIN_MS }.also { leftCard = null }

    /** For the lock button: the next person to open the app starts at the first card. */
    fun lockAndForget() {
        lock()
        leftCard = null
    }

    fun lock(now: Long = SystemClock.elapsedRealtime()) {
        if (state is AppState.Open) {
            leftCard = shownCard
            leftAt = now
        }
        session++
        if (state !is AppState.Locked) state = startState()
        message = null
        lockBackup()
        // Runs after any job in progress, never in the middle of one, and even if the app is closing.
        wiping.launch {
            vault?.close()
            vault = null
            cardKeys.forEach(CardKey::wipe)
            cardKeys.clear()
            openedBackup = null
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
            categories = opened.categories,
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
        const val BACKUP_DATE = "backup_date"
        const val BACKUP_OUTDATED = "backup_outdated"
        const val KEEP_PICKED_FILE_MS = 30 * 60 * 1000L
        const val RETURN_WITHIN_MS = 5 * 60 * 1000L

        /** One or two cards are typed again quickly. */
        const val CARDS_WORTH_A_BACKUP = 3
    }
}
