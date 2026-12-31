package cardpotli.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What the activity does when the user leaves, waits or opens it twice. It uses the folder of the test app. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun openWallet() {
        deleteVault()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.model.createVault(TestPhone.PIN.bytes) }
        until("open") { it is AppState.Open }
    }

    @After
    fun cleanUp() {
        scenario.close()
        deleteVault()
    }

    private fun deleteVault() {
        context.noBackupFilesDir.listFiles().orEmpty().forEach { it.deleteRecursively() }
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun state(): AppState {
        lateinit var state: AppState
        scenario.onActivity { state = it.model.state }
        return state
    }

    private fun until(what: String, condition: (AppState) -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 30_000
        while (!condition(state())) {
            check(SystemClock.elapsedRealtime() < end) { "Never happened: $what" }
            Thread.sleep(20)
        }
    }

    @Test
    fun leavingTheAppLocksIt() {
        scenario.moveToState(Lifecycle.State.CREATED)
        assertIs<AppState.Locked>(state())
    }

    @Test
    fun rebuildingTheScreenDoesNotLock() {
        scenario.recreate()
        assertIs<AppState.Open>(state())
    }

    @Test
    fun theAppLocksWhenNobodyUsesIt() {
        scenario.onActivity {
            it.idleLockMs = 1_500
            it.onUserInteraction()
        }
        Thread.sleep(1_000)
        scenario.onActivity { it.onUserInteraction() }
        Thread.sleep(1_000)
        assertIs<AppState.Open>(state(), "every use starts the time again")
        until("locked") { it is AppState.Locked }
    }

    @Test
    fun aBuildForRealCardsBlocksScreenshotsAndTouchesThroughOtherApps() {
        scenario.onActivity {
            assertEquals(0, it.window.attributes.flags and FLAG_SECURE, "the test build allows them")
            it.protectScreen(allowsScreenshots = false)
            assertEquals(FLAG_SECURE, it.window.attributes.flags and FLAG_SECURE)
            assertTrue(it.window.decorView.filterTouchesWhenObscured)
            assertFalse(it.window.decorView.isImportantForAutofill)
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, it.window.decorView.importantForAutofill)
        }
    }

    /** Two open wallets would overwrite each other's cards. */
    @Test
    fun theAppCannotBeOpenTwice() {
        val again = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        context.startActivity(again)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(1_000)
        assertEquals(1, context.getSystemService(ActivityManager::class.java).appTasks.count { it.taskInfo?.numActivities != 0 })
        assertIs<AppState.Open>(state())
    }
}
