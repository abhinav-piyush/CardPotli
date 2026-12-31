package cardpotli.app.ui

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.core.vault.PasswordRules

/** What is typed in a password box. Android does not save it, and leaving the screen clears it. */
internal class PasswordEntry : RememberObserver {
    val field = TextFieldState()
    val isEmpty get() = field.text.isEmpty()

    /** Hands over the password and clears the box. The receiver must wipe the bytes. */
    fun take(): ByteArray = PasswordRules.toBytes(field.text).also { clear() }

    fun clear() {
        field.clearText()
        field.undoState.clearHistory()
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = clear()
    override fun onAbandoned() = clear()
}

@Composable
internal fun PasswordBox(
    entry: PasswordEntry,
    label: Int,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
) {
    CountsAsUse(entry.field)
    var visible by remember { mutableStateOf(false) }
    PrivateKeyboard {
        OutlinedSecureTextField(
            entry.field,
            modifier.fillMaxWidth().semantics { isSensitiveData = true },
            label = { Text(stringResource(label)) },
            trailingIcon = {
                IconButton({ visible = !visible }) {
                    Icon(
                        painterResource(if (visible) R.drawable.ic_password_hide else R.drawable.ic_password_show),
                        stringResource(if (visible) R.string.password_hide else R.string.password_show),
                    )
                }
            },
            isError = isError,
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = imeAction,
            ),
            onKeyboardAction = { next -> if (imeAction == ImeAction.Done) onDone() else next() },
        )
    }
}

/** Asks for the current second password, says what is wrong with it, and what to do when it is forgotten. */
@Composable
internal fun CurrentPassword(
    entry: PasswordEntry,
    problem: LockProblem?,
    secondsLeft: Long,
    isBusy: Boolean,
    onDone: () -> Unit,
    onLock: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val focus = remember { FocusRequester() }
    var forgotten by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    PasswordBox(entry, R.string.password, Modifier.focusRequester(focus), isError = problem is LockProblem.WrongPassword, onDone = onDone)
    Outcome(lockProblemText(problem, secondsLeft), if (isBusy) stringResource(R.string.checking) else null, secondsLeft)
    if (forgotten) {
        Text(
            stringResource(R.string.password_forgot_how),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onLock, Modifier.align(Alignment.End)) { Text(stringResource(R.string.lock_now)) }
    } else {
        TextButton({ forgotten = true }) { Text(stringResource(R.string.password_forgot)) }
    }
}

/** Holds an action back until the second password was right. The action runs once at most. */
internal class SecretsGate(private val model: AppModel) {
    private var action by mutableStateOf<(() -> Unit)?>(null)
    var problem by mutableStateOf<LockProblem?>(null)
        private set
    val isAsking get() = action != null

    fun ask(action: () -> Unit) {
        problem = model.passwordWait()
        this.action = action
    }

    fun cancel() {
        action = null
    }

    /** [password] is wiped by the model. */
    fun submit(password: ByteArray) = model.openSecrets(password) {
        problem = it
        if (it == null) action.also { cancel() }?.invoke()
    }
}

/**
 * Returns a function that runs an action which needs card secrets: showing, copying, adding or
 * editing. While the second password is needed, it asks for that first and then runs the action.
 */
@Composable
fun rememberSecretsGate(model: AppModel, state: AppState.Open): (action: () -> Unit) -> Unit {
    val gate = remember(model) { SecretsGate(model) }
    if (gate.isAsking) SecretsDialog(gate, model.isBusy, model::lock)
    return { action -> if (state.secretsLocked) gate.ask(action) else action() }
}

@Composable
private fun SecretsDialog(gate: SecretsGate, isBusy: Boolean, onLock: () -> Unit) {
    val entry = remember { PasswordEntry() }
    val secondsLeft = secondsUntil((gate.problem as? LockProblem.MustWait)?.untilUptime)
    val canSubmit = !isBusy && secondsLeft == 0L && !entry.isEmpty
    // The second look at the box catches a second tap before the screen is drawn again.
    val submit = { if (canSubmit && !entry.isEmpty) gate.submit(entry.take()) }
    AlertDialog(
        onDismissRequest = gate::cancel,
        confirmButton = { Button(submit, enabled = canSubmit) { Text(stringResource(R.string.next)) } },
        dismissButton = { TextButton(gate::cancel) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.password_enter), style = MaterialTheme.typography.titleLarge) },
        text = {
            ProtectDialog()
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CurrentPassword(entry, gate.problem, secondsLeft, isBusy, submit, onLock)
            }
        },
        // A tap next to the dialog should not throw away a half typed password.
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

/** A dialog has its own window, which does not get the protection that MainActivity gives to the main one. */
@Composable
private fun ProtectDialog() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.setHideOverlayWindows(true)
        window.decorView.filterTouchesWhenObscured = true
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }
}
