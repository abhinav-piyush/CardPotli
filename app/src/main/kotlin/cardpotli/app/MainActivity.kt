package cardpotli.app

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import cardpotli.app.ui.CardPotliApp

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private val idleTimer = Handler(Looper.getMainLooper())

    /** The keypad on the screen, if there is one. It gets the keys of a connected keyboard before anything else. */
    var onKey: ((KeyEvent) -> Boolean)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        protectScreen()
        enableEdgeToEdge()
        setContent { CardPotliApp(model) }
    }

    override fun onStart() {
        super.onStart()
        onUserInteraction()
        ClipboardCleaner.clearIfOverdue(this)
    }

    override fun onStop() {
        super.onStop()
        idleTimer.removeCallbacksAndMessages(null)
        if (!isChangingConfigurations) model.lock() // Also runs when the screen turns off.
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        idleTimer.removeCallbacksAndMessages(null)
        idleTimer.postDelayed(model::lock, IDLE_LOCK_MS)
    }

    @SuppressLint("RestrictedApi") // Android's own public method. Only the library's copy of it is marked as internal.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (onKey?.invoke(event) != true) return super.dispatchKeyEvent(event)
        onUserInteraction()
        return true
    }

    private fun protectScreen() {
        // Debug builds allow screenshots and must only ever hold test cards.
        if (!BuildConfig.DEBUG) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        }
        window.setHideOverlayWindows(true)
        window.decorView.apply {
            filterTouchesWhenObscured = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
    }

    private companion object {
        const val IDLE_LOCK_MS = 2 * 60 * 1000L
    }
}
