package cardpotli.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.vault.PasswordRules
import kotlinx.coroutines.delay

private const val HIDE_CODE_AFTER_MS = 60_000L

/** The Security group in Settings: app PIN, second password, recovery code. */
@Composable
fun SecuritySettings(state: AppState.Open, onOpen: (SettingPage) -> Unit) = SettingsGroup(stringResource(R.string.security)) {
    SettingRow(stringResource(R.string.app_pin), stringResource(R.string.app_pin_detail), { onOpen(SettingPage.CHANGE_PIN) })
    SettingRow(
        stringResource(R.string.password),
        stringResource(if (state.hasSecondPassword) R.string.on else R.string.off),
        { onOpen(SettingPage.SECOND_PASSWORD) },
    )
    SettingRow(stringResource(R.string.recovery_code), stringResource(R.string.recovery_code_show), { onOpen(SettingPage.RECOVERY_CODE) })
}

@Composable
fun ChangePinScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    var done by remember { mutableStateOf(false) }
    if (done) {
        DonePage(R.string.pin_changed, R.string.pin_changed_text, onBack)
        return
    }
    AfterProof(model, state, onBack) { proof ->
        var problem by remember { mutableStateOf<LockProblem?>(null) }
        ChoosePin(
            stringResource(R.string.pin_new),
            stringResource(R.string.pin_choose_hint),
            changing(model),
            failedChangeText(problem),
            onBack,
        ) { newPin ->
            model.changePin(proof.pin(), proof.password(), newPin) {
                problem = it
                done = it == null
            }
        }
    }
}

private enum class PasswordTask(val action: Int, val doneTitle: Int, val doneText: Int) {
    TURN_ON(R.string.password_turn_on, R.string.password_is_on, R.string.password_is_on_text),
    CHANGE(R.string.password_change, R.string.password_is_changed, R.string.password_is_changed_text),
    TURN_OFF(R.string.password_turn_off, R.string.password_is_off, R.string.password_is_off_text),
}

@Composable
fun SecondPasswordScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    var chosen by remember { mutableStateOf<PasswordTask?>(null) }
    var done by remember { mutableStateOf(false) }
    val task = chosen
    if (task == null) {
        AboutPassword(state.hasSecondPassword, onBack) { chosen = it }
        return
    }
    if (done) {
        DonePage(task.doneTitle, task.doneText, onBack)
        return
    }
    val cancel = { chosen = null }
    AfterProof(model, state, cancel) { proof ->
        var problem by remember { mutableStateOf<LockProblem?>(null) }
        val change = { newPassword: ByteArray? ->
            model.changePassword(proof.pin(), proof.password(), newPassword) {
                problem = it
                done = it == null
            }
        }
        if (task == PasswordTask.TURN_OFF) {
            FormPage(stringResource(R.string.password_off_title), { if (!model.isBusy) cancel() }) {
                Text(stringResource(R.string.password_off_text), style = MaterialTheme.typography.bodyLarge)
                Outcome(failedChangeText(problem), changing(model))
                WideButton(stringResource(task.action), enabled = !model.isBusy) { change(null) }
            }
        } else {
            NewPassword(stringResource(task.action), changing(model), failedChangeText(problem), cancel, change)
        }
    }
}

@Composable
private fun changing(model: AppModel): String? = if (model.isBusy) stringResource(R.string.changing) else null

@Composable
private fun AboutPassword(isOn: Boolean, onBack: () -> Unit, onTask: (PasswordTask) -> Unit) =
    FormPage(stringResource(R.string.password), onBack) {
        for (line in listOf(R.string.password_does, R.string.password_leaves, R.string.password_code)) {
            Text(stringResource(line), style = MaterialTheme.typography.bodyLarge)
        }
        val button = Modifier.padding(top = 8.dp)
        if (isOn) {
            WideButton(stringResource(R.string.password_change), button) { onTask(PasswordTask.CHANGE) }
            OutlinedButton(
                { onTask(PasswordTask.TURN_OFF) },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = MaterialTheme.shapes.small,
            ) { Text(stringResource(R.string.password_turn_off), style = MaterialTheme.typography.titleMedium) }
        } else {
            WideButton(stringResource(R.string.password_turn_on), button) { onTask(PasswordTask.TURN_ON) }
        }
    }

/** [onChosen] gets a password that follows the rules and was typed twice, and must wipe it. */
@Composable
private fun NewPassword(action: String, working: String?, failure: String?, onBack: () -> Unit, onChosen: (ByteArray) -> Unit) {
    val first = remember { PasswordEntry() }
    val second = remember { PasswordEntry() }
    val focus = remember { FocusRequester() }
    var different by remember { mutableStateOf(false) }
    fun canSubmit() = working == null && !second.isEmpty && PasswordRules.isAccepted(first.field.text)
    val submit = {
        if (canSubmit()) {
            val password = first.take()
            val repeated = second.take()
            different = !password.contentEquals(repeated)
            repeated.fill(0)
            if (different) {
                password.fill(0)
                focus.requestFocus()
            } else {
                onChosen(password)
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    FormPage(stringResource(R.string.password_choose), { if (working == null) onBack() }) {
        Text(stringResource(R.string.password_rules), style = MaterialTheme.typography.bodyLarge)
        PasswordBox(first, R.string.password_new, Modifier.focusRequester(focus), imeAction = ImeAction.Next)
        PasswordBox(second, R.string.password_repeat, onDone = submit)
        Outcome(if (different) stringResource(R.string.password_different) else failure, working)
        WideButton(action, enabled = canSubmit(), onClick = submit)
    }
}

@Composable
fun RecoveryCodeScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    var asked by remember { mutableStateOf(false) }
    if (!asked) {
        FormPage(stringResource(R.string.recovery_code), onBack) {
            Text(stringResource(R.string.recovery_code_why), style = MaterialTheme.typography.bodyLarge)
            WideButton(stringResource(R.string.recovery_code_show), Modifier.padding(top = 8.dp)) { asked = true }
        }
        return
    }
    val hide = { asked = false }
    AfterProof(model, state, hide) { proof ->
        var code by remember { mutableStateOf<RecoveryCode?>(null) }
        var problem by remember { mutableStateOf<LockProblem?>(null) }
        LaunchedEffect(Unit) {
            model.showRecoveryCode(proof.pin(), proof.password()) { shown, failure ->
                code = shown
                problem = failure
            }
        }
        LaunchedEffect(code) {
            if (code != null) {
                delay(HIDE_CODE_AFTER_MS)
                hide()
            }
        }
        FormPage(stringResource(R.string.recovery_code), hide) {
            val shown = code
            if (shown == null) {
                Outcome(problemText(problem), if (model.isBusy) stringResource(R.string.checking) else null)
            } else {
                Text(stringResource(R.string.recovery_code_hides), style = MaterialTheme.typography.bodyLarge)
                CodeGroups(remember(shown) { shown.display().split('-') })
            }
        }
    }
}
