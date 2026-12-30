package cardpotli.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.core.backup.BackupFile
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileNotFoundException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

/** A file as another app stores it. See [FaultyDocuments] for the kinds of failure. */
class TestFile(val name: String = "test-${System.nanoTime()}") {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val resolver = instrumentation.targetContext.contentResolver

    fun uri(fault: String = "good"): Uri = Uri.parse("content://${instrumentation.context.packageName}.documents/$fault/$name")

    /** The file picker creates an empty file. */
    fun create(content: ByteArray = ByteArray(0)) = apply { resolver.openOutputStream(uri(), "wt")!!.use { it.write(content) } }

    fun content(): ByteArray? = try {
        resolver.openInputStream(uri())!!.use { it.readBytes() }
    } catch (_: FileNotFoundException) {
        null
    }
}

/** Every way in which another app can fail to store a backup, with a real second app. */
@RunWith(AndroidJUnit4::class)
class BackupDocumentsTest {
    private val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
    private val documents = BackupDocuments(resolver, settle = 4.seconds, limit = 8.seconds)
    private val backup = ByteArray(300_000) { (it * 31 + 7).toByte() }

    private fun save(file: TestFile, fault: String) = runBlocking { documents.save(file.uri(fault), backup) }

    @Test
    fun aWorkingAppStoresTheWholeFile() {
        for (fault in listOf("good", "only-w", "slow")) {
            val file = TestFile().create()
            assertEquals(SaveResult.SAVED, save(file, fault), fault)
            assertContentEquals(backup, file.content(), fault)
        }
    }

    @Test
    fun aLongerOldFileIsReplacedCompletely() {
        val file = TestFile().create(ByteArray(400_000) { 1 })
        assertEquals(SaveResult.SAVED, save(file, "good"))
        assertContentEquals(backup, file.content())
    }

    @Test
    fun aFailureIsNeverReportedAsSavedAndLeavesNoNewFile() {
        for (fault in listOf("refuses", "forgets", "short", "changes", "hangs-up", "full")) {
            val file = TestFile().create()
            assertEquals(SaveResult.FAILED, save(file, fault), fault)
            assertNull(file.content(), fault)
        }
    }

    @Test
    fun aFileWithAnOldTailIsNotABackup() {
        val file = TestFile().create(ByteArray(300_001) { 1 })
        assertEquals(SaveResult.FAILED, save(file, "keeps-tail"))
    }

    @Test
    fun aFileThatHadContentIsNeverDeleted() {
        val old = ByteArray(5_000) { 9 }
        val file = TestFile().create(old)
        assertEquals(SaveResult.FAILED, save(file, "refuses"))
        assertContentEquals(old, file.content())
        runBlocking { documents.deleteIfEmpty(file.uri()) }
        assertContentEquals(old, file.content())
    }

    @Test
    fun anAppThatNeverAnswersEndsInTooSlow() {
        val (result, time) = measureTimedValue { save(TestFile().create(), "hangs") }
        assertEquals(SaveResult.TOO_SLOW, result)
        assertTrue(time < 12.seconds, "$time")
    }

    @Test
    fun anEmptyFileOfTheFilePickerIsDeleted() {
        val file = TestFile().create()
        runBlocking { documents.deleteIfEmpty(file.uri()) }
        assertNull(file.content())
    }

    @Test
    fun readingStopsAtTheLargestPossibleBackup() = runBlocking {
        val file = TestFile().create(backup)
        assertContentEquals(backup, documents.read(file.uri()))
        assertEquals(BackupFile.MAX_FILE_LENGTH + 1, documents.read(file.uri("endless"))?.size)
        assertNull(documents.read(file.uri("hangs")))
        assertNull(documents.read(TestFile().uri()))
    }
}
