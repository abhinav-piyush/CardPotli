package cardpotli.app.vault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cardpotli.core.vault.HardwareKeyException
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs on a phone or emulator, because it needs the real key storage. */
@RunWith(AndroidJUnit4::class)
class HardwareKeysTest {
    private val keys = AndroidHardwareKeys(InstrumentationRegistry.getInstrumentation().targetContext)
    private val input = ByteArray(32) { it.toByte() }

    @After
    fun cleanUp() = keys.keepOnly(emptySet())

    @Test
    fun answersStayTheSameAndDifferPerKeyAndInput() {
        keys.create("a")
        keys.create("b")
        val answer = keys.hmac("a", input)
        assertEquals(32, answer.size)
        assertContentEquals(answer, AndroidHardwareKeys(InstrumentationRegistry.getInstrumentation().targetContext).hmac("a", input))
        assertFalse(answer.contentEquals(keys.hmac("b", input)))
        assertFalse(answer.contentEquals(keys.hmac("a", input + 0)))
    }

    @Test
    fun theKeyCannotBeReadOut() {
        keys.create("a")
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey("a", null)
        assertNull(key.encoded)
    }

    @Test
    fun aMissingKeyIsReportedAsLost() {
        assertTrue(assertFailsWith<HardwareKeyException> { keys.hmac("missing", input) }.lost)
    }

    @Test
    fun onlyTheNamedKeysAreKept() {
        for (name in listOf("a", "b", "c")) keys.create(name)
        keys.keepOnly(setOf("b"))
        assertEquals(32, keys.hmac("b", input).size)
        for (name in listOf("a", "c")) assertFailsWith<HardwareKeyException> { keys.hmac(name, input) }
    }
}
