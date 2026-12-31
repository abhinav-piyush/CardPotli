package cardpotli.app

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants.EDQUOT
import android.system.OsConstants.EIO
import android.system.OsConstants.ENOSPC
import cardpotli.core.backup.BackupFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileOutputStream
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

enum class SaveResult { SAVED, FAILED, TOO_SLOW }

/** Whether a file is stored in this phone and would be lost with it. False if that is not certain. */
val Uri.isOnThisPhone: Boolean
    get() = when (authority) {
        "com.android.providers.downloads.documents", "com.android.providers.media.documents" -> true

        // Memory cards and USB sticks have a number in place of these names.
        "com.android.externalstorage.documents" ->
            pathSegments.getOrNull(1).orEmpty().let { it.startsWith("primary:") || it.startsWith("home:") }

        else -> false
    }

/**
 * Reads and writes backup files through the app that the user picked, such as Google Drive. That
 * app can fail in any way or never answer, so nothing it says is trusted and every call ends.
 *
 * @param settle how long a file may take to read back correctly. Some apps store it in the background.
 * @param limit when to stop waiting for an answer
 */
class BackupDocuments(
    private val resolver: ContentResolver,
    private val settle: Duration = 20.seconds,
    private val limit: Duration = 60.seconds,
) {
    // Separate from the caller, because a call into another app cannot be interrupted, only left behind.
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Reports SAVED only after the same bytes were read back. A new file that failed is deleted. */
    suspend fun save(uri: Uri, bytes: ByteArray): SaveResult = answer {
        val wasEmpty = isEmpty(uri)
        val saved = attempt { write(uri, bytes) } != null && readsBackAs(uri, bytes)
        if (!saved && wasEmpty) delete(uri)
        if (saved) SaveResult.SAVED else SaveResult.FAILED
    } ?: SaveResult.TOO_SLOW

    /** Returns null if the file cannot be read. Reads one byte more than a backup may have, never a whole film. */
    suspend fun read(uri: Uri): ByteArray? = answer { attempt { readUpTo(uri, BackupFile.MAX_FILE_LENGTH + 1) } }

    /** The file picker creates the file before the app can write to it. */
    suspend fun deleteIfEmpty(uri: Uri) {
        answer { if (isEmpty(uri)) delete(uri) }
    }

    private suspend fun <T> answer(call: suspend () -> T): T? {
        val answer = scope.async { call() }
        return withTimeoutOrNull(limit) { answer.await() }
    }

    private fun isEmpty(uri: Uri) = attempt { readUpTo(uri, 1).isEmpty() } == true

    private fun delete(uri: Uri) = attempt { DocumentsContract.deleteDocument(resolver, uri) }

    private suspend fun readsBackAs(uri: Uri, bytes: ByteArray): Boolean {
        val end = TimeSource.Monotonic.markNow() + settle
        while (true) {
            if (attempt { readUpTo(uri, bytes.size + 1) }.contentEquals(bytes)) return true
            if (end.hasPassedNow()) return false
            delay(500.milliseconds)
        }
    }

    private fun write(uri: Uri, bytes: ByteArray) {
        // "wt" also shortens a longer file that is being replaced, but not every app supports it.
        val stream = attempt { resolver.openOutputStream(uri, "wt") } ?: resolver.openOutputStream(uri, "w") ?: throw IOException("No file")
        stream.use {
            it.write(bytes)
            it.flush()
            if (it is FileOutputStream) sync(it)
        }
    }

    /** Waits until the file is on the disk. Cloud apps often hand out a pipe, for which this means nothing. */
    private fun sync(stream: FileOutputStream) = try {
        Os.fsync(stream.fd)
    } catch (e: ErrnoException) {
        if (e.errno in listOf(EIO, ENOSPC, EDQUOT)) throw e else Unit
    }

    private fun readUpTo(uri: Uri, limit: Int): ByteArray {
        val stream = resolver.openInputStream(uri) ?: throw IOException("No file")
        val bytes = ByteArray(limit)
        var size = 0
        stream.use {
            while (size < limit) {
                val count = it.read(bytes, size, limit - size)
                if (count < 0) break
                size += count
            }
        }
        return bytes.copyOf(size)
    }

    /** Other apps can pass any exception on to this one. */
    private fun <T> attempt(call: () -> T): T? = try {
        call()
    } catch (_: Exception) {
        null
    }
}
