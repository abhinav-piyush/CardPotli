package cardpotli.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.vault.PasswordRules
import kotlinx.coroutines.delay

private const val HIDE_CODE_AFTER_SECONDS = 60

/** The Security group in Settings: app PIN, second password, recovery code. */
@Composable
fun SecuritySettings(state: AppState.Open, onOpen: (SettingPage) -> Unit) = SettingsGroup(stringResource(R.string.security)) {
    SettingRow(stringResource(R.string.app_pin), value = stringResource(R.string.change), onClick = { onOpen(SettingPage.CHANGE_PIN) })
    SettingRow(
        stringResource(R.string.password),
        value = stringResource(if (state.hasSecondPassword) R.string.on else R.string.off),
        onClick = { onOpen(SettingPage.SECOND_PASSWORD) },
    )
    SettingRow(
        stringResource(R.string.recovery_code),
        value = stringResource(R.string.show),
        onClick = { onOpen(SettingPage.RECOVERY_CODE) },
    )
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
            FormPage(
                stringResource(R.string.password_off_title),
                { if (!model.isBusy) cancel() },
                buttons = { WideButton(stringResource(task.action), enabled = !model.isBusy) { change(null) } },
            ) {
                Text(stringResource(R.string.password_off_text), style = MaterialTheme.typography.bodyLarge)
                Outcome(failedChangeText(problem), changing(model))
            }
        } else {
            NewPassword(
                stringResource(R.string.password_choose),
                stringResource(R.string.password_rules),
                stringResource(task.action),
                changing(model),
                failedChangeText(problem),
                cancel,
                change,
            )
        }
    }
}

@Composable
private fun changing(model: AppModel): String? = if (model.isBusy) stringResource(R.string.changing) else null

@Composable
private fun AboutPassword(isOn: Boolean, onBack: () -> Unit, onTask: (PasswordTask) -> Unit) = FormPage(
    stringResource(R.string.password),
    onBack,
    buttons = {
        if (isOn) {
            WideButton(stringResource(R.string.password_change)) { onTask(PasswordTask.CHANGE) }
            WideButton(stringResource(R.string.password_turn_off), quiet = true) { onTask(PasswordTask.TURN_OFF) }
        } else {
            WideButton(stringResource(R.string.password_turn_on)) { onTask(PasswordTask.TURN_ON) }
        }
    },
) {
    for (line in listOf(R.string.password_does, R.string.password_leaves, R.string.password_code)) {
        Text(stringResource(line), style = MaterialTheme.typography.bodyLarge)
    }
}

/** [onChosen] gets a password that follows the rules and was typed twice, and must wipe it. */
@Composable
internal fun NewPassword(
    title: String,
    rules: String,
    action: String,
    working: String?,
    failure: String?,
    onBack: () -> Unit,
    onChosen: (ByteArray) -> Unit,
) {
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
    FormPage(
        title,
        { if (working == null) onBack() },
        buttons = { WideButton(action, enabled = canSubmit(), onClick = submit) },
    ) {
        Text(rules, style = MaterialTheme.typography.bodyLarge)
        PasswordBox(first, R.string.password_new, Modifier.focusRequester(focus), imeAction = ImeAction.Next)
        PasswordBox(second, R.string.password_repeat, onDone = submit)
        Outcome(if (different) stringResource(R.string.password_different) else failure, working)
    }
}

@Composable
fun RecoveryCodeScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    var asked by remember { mutableStateOf(false) }
    if (!asked) {
        FormPage(
            stringResource(R.string.recovery_code),
            onBack,
            buttons = { WideButton(stringResource(R.string.recovery_code_show)) { asked = true } },
        ) { Text(stringResource(R.string.recovery_code_why), style = MaterialTheme.typography.bodyLarge) }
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
        var timeLeft by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(code) {
            if (code == null) return@LaunchedEffect
            repeat(HIDE_CODE_AFTER_SECONDS * 4) {
                timeLeft = 1 - it / (HIDE_CODE_AFTER_SECONDS * 4f)
                delay(250)
            }
            hide()
        }
        FormPage(
            stringResource(R.string.recovery_code),
            hide,
            buttons = if (code == null) null else ({ WideButton(stringResource(R.string.recovery_code_hide), onClick = hide) }),
            beads = if (code == null) Beads.None else Beads.Time { timeLeft },
        ) {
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
