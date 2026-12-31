package cardpotli.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.LockProblem
import cardpotli.app.R

/**
 * The current PIN and second password as typed. A change needs both again at its end, because it replaces every lock.
 * [pin] and [password] give copies, which the model wipes. The originals are wiped when the user leaves.
 */
internal class Proof : RememberObserver {
    private var heldPin = ByteArray(0)
    private var heldPassword: ByteArray? = null

    fun pin(): ByteArray = heldPin.copyOf()

    fun password(): ByteArray? = heldPassword?.copyOf()

    fun holdPin(typed: ByteArray) {
        heldPin.fill(0)
        heldPin = typed
    }

    fun holdPassword(typed: ByteArray?) {
        heldPassword?.fill(0)
        heldPassword = typed
    }

    private fun wipe() {
        holdPin(ByteArray(0))
        holdPassword(null)
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = wipe()
    override fun onAbandoned() = wipe()
}

/**
 * Asks for the PIN, and for the second password if there is one, before it shows [content]. These pages tell the user
 * early about a mistake. The lock itself is in the vault, which has to open again with both for every change.
 */
@Composable
internal fun AfterProof(model: AppModel, state: AppState.Open, onBack: () -> Unit, content: @Composable (Proof) -> Unit) {
    val proof = remember { Proof() }
    val needsPassword = remember { state.hasSecondPassword }
    var isPinRight by remember { mutableStateOf(false) }
    var isPasswordRight by remember { mutableStateOf(false) }
    // Going back in the middle of a change would hide whether it worked.
    val back = { if (!model.isBusy) onBack() }
    BackHandler(onBack = back)
    if (!isPinRight) {
        CurrentPinPage(model, proof, back) { isPinRight = true }
    } else if (needsPassword && !isPasswordRight) {
        CurrentPasswordPage(model, proof, back) { isPasswordRight = true }
    } else {
        content(proof)
    }
}

@Composable
private fun CurrentPinPage(model: AppModel, proof: Proof, onBack: () -> Unit, onRight: () -> Unit) {
    val entry = remember { PinEntry() }
    var problem by remember { mutableStateOf(model.pinWait()) }
    val secondsLeft = secondsUntil((problem as? LockProblem.MustWait)?.untilUptime)
    PinPage(
        title = stringResource(R.string.unlock_title),
        hint = stringResource(R.string.pin_current_hint),
        entry = entry,
        problem = lockProblemText(problem, secondsLeft),
        working = if (model.isBusy) stringResource(R.string.checking) else null,
        onBack = onBack,
        secondsLeft = secondsLeft,
        refusal = problem,
        onOk = {
            proof.holdPin(entry.take())
            model.checkPin(proof.pin()) {
                problem = it
                if (it == null) onRight()
            }
        },
    )
}

@Composable
private fun CurrentPasswordPage(model: AppModel, proof: Proof, onBack: () -> Unit, onRight: () -> Unit) {
    val entry = remember { PasswordEntry() }
    var problem by remember { mutableStateOf(model.passwordWait()) }
    val secondsLeft = secondsUntil((problem as? LockProblem.MustWait)?.untilUptime)
    val canSubmit = !model.isBusy && secondsLeft == 0L && !entry.isEmpty
    val submit = {
        if (canSubmit && !entry.isEmpty) {
            proof.holdPassword(entry.take())
            model.openSecrets(checkNotNull(proof.password())) {
                problem = it
                if (it == null) onRight()
            }
        }
    }
    FormPage(
        stringResource(R.string.password_enter),
        onBack,
        buttons = { WideButton(stringResource(R.string.next), enabled = canSubmit, onClick = submit) },
    ) {
        CurrentPassword(entry, problem, secondsLeft, model.isBusy, submit, model::lock)
    }
}

/** A page of text and fields, with its [buttons] on the cloth. */
@Composable
internal fun FormPage(
    title: String,
    onBack: () -> Unit,
    buttons: (@Composable ColumnScope.() -> Unit)? = null,
    beads: Beads = Beads.None,
    content: @Composable ColumnScope.() -> Unit,
) = Page(job = "form", cloth = { if (buttons != null) ClothButtons(buttons) }, beads = beads) {
    TopBar(title, onBack)
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

/** What went wrong, or [working] while a job runs. Both take the same room, so that the buttons below stay in place. */
@Composable
internal fun Outcome(problem: String?, working: String?, secondsLeft: Long = 0) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (working == null) {
        Spacer(Modifier.height(4.dp))
        WaitingProblemText(problem, secondsLeft, TextAlign.Start)
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        Text(working, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun problemText(problem: LockProblem?): String? =
    lockProblemText(problem, secondsUntil((problem as? LockProblem.MustWait)?.untilUptime))

/** Says as well that the old PIN and password still work. */
@Composable
internal fun failedChangeText(problem: LockProblem?): String? =
    problemText(problem)?.let { it + " " + stringResource(R.string.nothing_changed) }

@Composable
internal fun DonePage(
    title: Int,
    text: Int,
    onDone: () -> Unit,
    button: Int = R.string.done,
    picture: @Composable () -> Unit = {
        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(56.dp), MaterialTheme.colorScheme.primary)
    },
) = Page(
    job = "done",
    cloth = { ClothButtons { WideButton(stringResource(button), onClick = onDone) } },
) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenMargin),
        Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.rise().padding(bottom = 6.dp)) { picture() }
        Text(
            stringResource(title),
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}
