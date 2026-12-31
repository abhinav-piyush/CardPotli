package cardpotli.app

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cardpotli.core.backup.BackupContent
import cardpotli.core.backup.BackupResult
import cardpotli.core.backup.RecoveryCode
import java.time.LocalDate

/** Android's file picker, for a new backup file or for one that exists. */
enum class FilePicker { NEW, EXISTING }

/** An encrypted backup that waits for the user to pick a place. [changes] is the count of card changes when it was made. */
class NewBackup(val file: ByteArray, val date: LocalDate, val changes: Int)

/** A decrypted backup. It never leaves the worker and is dropped when the app locks. */
class OpenedBackup(val content: BackupContent, val code: RecoveryCode)

/** How far restoring from a picked file has come. It holds counts, never cards. */
sealed interface Restore {
    data object Reading : Restore

    /** The file waits for its code. A new object takes the place of this one on every lock, which drops [typed]. */
    class NeedsCode(val ownCodeTried: Boolean = false) : Restore {
        var typed by mutableStateOf("")
        var isWrong by mutableStateOf(false)
    }

    /** @param new how many cards are not in the vault yet, or all of them if there is no vault */
    data class Found(val date: LocalDate, val cards: Int, val new: Int, val hasRoom: Boolean) : Restore

    data class Done(val added: Int, val skipped: Int) : Restore
}

/** What the last backup holds, compared with the cards in the app. */
enum class BackupCoverage { NONE, OUTDATED, CURRENT }

/** The end of a backup or of a failed restore. Shown even while the app is locked, so it says nothing about the cards. */
enum class BackupNotice(@param:StringRes val title: Int, @param:StringRes val text: Int) {
    SAVED(R.string.backup_saved, R.string.backup_saved_text),
    SAVED_HERE(R.string.backup_saved_here, R.string.backup_saved_here_text),
    NOT_SAVED(R.string.backup_not_saved, R.string.backup_not_saved_text),
    TOO_SLOW(R.string.backup_not_saved, R.string.backup_too_slow_text),
    INTERRUPTED(R.string.backup_not_saved, R.string.backup_interrupted_text),
    NOT_MADE(R.string.backup_not_saved, R.string.backup_not_made_text),
    NO_PICKER(R.string.backup_no_picker, R.string.backup_no_picker_text),
    UNREADABLE(R.string.restore_failed, R.string.restore_unreadable),
    NOT_A_BACKUP(R.string.restore_failed, R.string.restore_not_a_backup),
    NEWER_VERSION(R.string.restore_failed, R.string.restore_newer_version),
    DAMAGED(R.string.restore_failed, R.string.restore_damaged),
    NOT_ENOUGH_MEMORY(R.string.restore_failed, R.string.restore_no_memory),
    EMPTY(R.string.restore_failed, R.string.restore_empty),
    ;

    companion object {
        /** Returns null for a wrong code, because the user can type it again. */
        fun of(problem: BackupResult.Failed): BackupNotice? = when (problem) {
            BackupResult.Failed.NOT_A_BACKUP -> NOT_A_BACKUP
            BackupResult.Failed.NEWER_VERSION -> NEWER_VERSION
            BackupResult.Failed.DAMAGED -> DAMAGED
            BackupResult.Failed.NOT_ENOUGH_MEMORY -> NOT_ENOUGH_MEMORY
            BackupResult.Failed.WRONG_CODE -> null
        }
    }
}
