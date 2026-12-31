package cardpotli.app.ui

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.BuildConfig
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.core.backup.ParsedCode
import cardpotli.core.backup.RecoveryCode
import cardpotli.core.vault.PinRules
import kotlinx.coroutines.delay

/** Typed digits. Kept as bytes that can be overwritten, which a String does not allow. Leaving the screen wipes them. */
internal class PinEntry : RememberObserver {
    private val digits = ByteArray(PinRules.MAX_LENGTH)
    var size by mutableIntStateOf(0)
        private set
    val isLongEnough get() = size >= PinRules.MIN_LENGTH

    fun add(digit: Char) {
        if (size < digits.size) digits[size++] = digit.code.toByte()
    }

    fun deleteLast() {
        if (size > 0) digits[--size] = 0
    }

    /** Hands over the PIN and clears the entry. The receiver must wipe it. */
    fun take(): ByteArray = digits.copyOf(size).also { clear() }

    fun clear() {
        digits.fill(0)
        size = 0
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = clear()
    override fun onAbandoned() = clear()
}

@Composable
fun FirstRun(model: AppModel) {
    var started by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    if (restoring || model.restore != null) {
        RestoreScreen(model, onBack = { restoring = false })
        return
    }
    if (started) {
        BackHandler(enabled = !model.isBusy) { started = false }
        ChoosePin(model, stringResource(R.string.pin_choose), stringResource(R.string.pin_choose_hint), model::createVault)
        return
    }
    Page {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.welcome_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            for (line in listOf(R.string.welcome_phone, R.string.welcome_pin, R.string.welcome_code)) {
                Text(stringResource(line), style = MaterialTheme.typography.bodyLarge)
            }
            testBuildNote?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }
        WideButton(stringResource(R.string.welcome_start), Modifier.padding(horizontal = ScreenMargin)) { started = true }
        RestoreButton(Modifier.padding(horizontal = ScreenMargin, vertical = 8.dp)) { restoring = true }
    }
}

/** Debug builds lack some protections. See MainActivity. */
private val testBuildNote: String?
    @Composable get() = if (BuildConfig.DEBUG) stringResource(R.string.test_build) else null

@Composable
fun NewPin(model: AppModel) = ChoosePin(
    model,
    stringResource(R.string.pin_new),
    stringResource(R.string.pin_new_hint) + " " + stringResource(R.string.password_off_after_code),
    model::setNewPin,
)

@Composable
internal fun ChoosePin(model: AppModel, title: String, hint: String, onChosen: (ByteArray) -> Unit) {
    ChoosePin(
        title,
        hint,
        if (model.isBusy) stringResource(R.string.creating) else null,
        model.message?.let { stringResource(it) },
        onBack = null,
        onChosen,
    )
}

/** [onChosen] gets a PIN that was typed twice, and must wipe it. */
@Composable
internal fun ChoosePin(
    title: String,
    hint: String,
    working: String?,
    failure: String?,
    onBack: (() -> Unit)?,
    onChosen: (ByteArray) -> Unit,
) {
    val entry = remember { PinEntry() }
    var first by remember { mutableStateOf<ByteArray?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val repeating = first != null
    val startOver = {
        first?.fill(0)
        first = null
        entry.clear()
    }
    BackHandler(enabled = repeating && working == null, onBack = startOver)
    DisposableEffect(Unit) { onDispose { first?.fill(0) } }
    PinPage(
        title = if (repeating) stringResource(R.string.pin_repeat) else title,
        hint = if (repeating) stringResource(R.string.pin_repeat_hint) else hint,
        entry = entry,
        problem = problem?.let { stringResource(it) } ?: failure.takeIf { !repeating },
        working = working,
        onBack = if (repeating && onBack != null) startOver else onBack,
        onOk = {
            val pin = entry.take()
            val expected = first
            problem = null
            if (expected == null) {
                first = pin
            } else {
                if (expected.contentEquals(pin)) onChosen(pin) else problem = R.string.pin_different
                expected.fill(0)
                first = null
            }
        },
    )
}

@Composable
fun LockScreen(model: AppModel, problem: LockProblem?) {
    var usingCode by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    if (problem == LockProblem.Damaged && (restoring || model.restore != null)) {
        RestoreScreen(model, onBack = { restoring = false })
        return
    }
    if (usingCode) {
        BackHandler { usingCode = false }
        EnterCode(model, problem, onBack = { usingCode = false })
        return
    }
    val entry = remember { PinEntry() }
    val secondsLeft = secondsUntil((problem as? LockProblem.MustWait)?.untilUptime)
    PinPage(
        title = stringResource(R.string.unlock_title),
        hint = testBuildNote,
        entry = entry,
        problem = model.message?.let { stringResource(it) } ?: lockProblemText(problem, secondsLeft),
        working = if (model.isBusy) stringResource(R.string.unlock_working) else null,
        secondsLeft = secondsLeft,
        shakeOn = problem,
        onOk = { model.unlock(entry.take()) },
    ) {
        TextButton({ usingCode = true }, Modifier.align(Alignment.CenterHorizontally), enabled = !model.isBusy) {
            Text(stringResource(R.string.use_code))
        }
        if (problem == LockProblem.Damaged) RestoreButton(Modifier.padding(horizontal = ScreenMargin)) { restoring = true }
    }
}

/** What [problem] means for the user, or null if there is nothing to say, for example because a wait is over. */
@Composable
internal fun lockProblemText(problem: LockProblem?, secondsLeft: Long): String? = when (problem) {
    is LockProblem.WrongPin -> pluralStringResource(R.plurals.tries_left, problem.triesLeft, problem.triesLeft)
    is LockProblem.WrongPassword -> pluralStringResource(R.plurals.password_tries_left, problem.triesLeft, problem.triesLeft)
    is LockProblem.MustWait -> if (secondsLeft > 0) waitText(secondsLeft) else null
    LockProblem.KeyLost -> stringResource(R.string.key_lost)
    LockProblem.ChipSilent -> stringResource(R.string.error_chip)
    LockProblem.Damaged -> stringResource(R.string.damaged)
    LockProblem.NotSaved -> stringResource(R.string.error_storage)
    LockProblem.WrongCode, null -> null
}

@Composable
private fun waitText(seconds: Long) = stringResource(R.string.wait, DateUtils.formatElapsedTime(seconds))

/** A problem that shows every second of a wait, but lets a screen reader announce it only every half minute. */
@Composable
internal fun WaitingProblemText(text: String?, secondsLeft: Long, textAlign: TextAlign = TextAlign.Center) {
    val spoken = if (secondsLeft == 0L) text.orEmpty() else waitText((secondsLeft + 29) / 30 * 30)
    Text(
        text.orEmpty(),
        Modifier.clearAndSetSemantics {
            contentDescription = spoken
            liveRegion = LiveRegionMode.Polite
        },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = textAlign,
    )
}

/** Counts down to [uptime]. */
@Composable
internal fun secondsUntil(uptime: Long?): Long {
    fun left() = if (uptime == null) 0 else (uptime - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0) / 1000
    var seconds by remember(uptime) { mutableLongStateOf(left()) }
    LaunchedEffect(uptime) {
        while (seconds > 0) {
            delay(250)
            seconds = left()
        }
    }
    return seconds
}

@Composable
internal fun PinPage(
    title: String,
    hint: String?,
    entry: PinEntry,
    problem: String?,
    working: String?,
    onOk: () -> Unit,
    onBack: (() -> Unit)? = null,
    secondsLeft: Long = 0,
    shakeOn: LockProblem? = null,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeOn) {
        val isWrong = shakeOn is LockProblem.WrongPin || shakeOn is LockProblem.MustWait
        if (isWrong) for (offset in listOf(8f, -8f, 5f, -5f, 0f)) shake.animateTo(offset, tween(50))
    }
    val canType = secondsLeft == 0L && working == null
    KeypadPage({
        if (onBack != null) TopBar("", { if (working == null) onBack() })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            if (hint != null) {
                Text(
                    hint,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
            PinDots(entry.size, Modifier.graphicsLayer { translationX = shake.value.dp.toPx() })
            if (working != null) {
                Text(working, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            } else {
                WaitingProblemText(problem, secondsLeft)
            }
        }
    }) {
        DigitKeypad(
            onDigit = { if (canType) entry.add(it) },
            onDelete = { if (canType) entry.deleteLast() },
            onOk = { if (entry.isLongEnough) onOk() },
            modifier = Modifier.padding(horizontal = 32.dp),
            okEnabled = canType && entry.isLongEnough,
        )
        below()
        Spacer(Modifier.size(12.dp))
    }
}

/** Shows how many digits were typed, never which ones. */
@Composable
private fun PinDots(count: Int, modifier: Modifier) {
    val spoken = pluralStringResource(R.plurals.pin_entered, count, count)
    val colours = MaterialTheme.colorScheme
    Row(
        modifier.padding(vertical = 8.dp).clearAndSetSemantics {
            contentDescription = spoken
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(maxOf(count, PinRules.MIN_LENGTH)) { index ->
            val dot = Modifier.size(14.dp)
            Box(if (index < count) dot.background(colours.primary, CircleShape) else dot.border(1.5.dp, colours.outline, CircleShape))
        }
    }
}

@Composable
fun WriteDownCode(code: RecoveryCode, onConfirmed: () -> Unit) {
    val groups = remember(code) { code.display().split('-') }
    var checking by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    BackHandler(enabled = checking) { checking = false }
    KeypadPage({
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Text(
                stringResource(if (checking) R.string.code_check else R.string.code_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                stringResource(if (checking) R.string.code_check_hint else R.string.code_why),
                style = MaterialTheme.typography.bodyLarge,
            )
            CodeGroups(if (checking) listOf(typed.padEnd(4, '·')) else groups)
            ProblemText(if (checking && wrong) stringResource(R.string.code_check_wrong) else null)
        }
    }) {
        if (checking) {
            CodeKeypad(
                onCharacter = {
                    wrong = false
                    typed += it
                    if (typed == groups.last()) {
                        onConfirmed()
                    } else if (typed.length == 4) {
                        typed = ""
                        wrong = true
                    }
                },
                onDelete = { typed = typed.dropLast(1) },
                modifier = Modifier.padding(12.dp),
            )
        } else {
            WideButton(stringResource(R.string.code_written), Modifier.padding(ScreenMargin)) { checking = true }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CodeGroups(groups: List<String>) {
    FlowRow(
        Modifier.semantics { isSensitiveData = true },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (group in groups) {
            Text(
                group,
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    // Read out one character at a time.
                    .semantics { contentDescription = group.toList().joinToString(" ") },
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.headlineSmall,
            )
        }
    }
}

@Composable
private fun EnterCode(model: AppModel, problem: LockProblem?, onBack: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    var typo by remember { mutableStateOf(false) }
    KeypadPage({
        TopBar("", onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.code_enter),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(stringResource(R.string.code_enter_hint), style = MaterialTheme.typography.bodyLarge)
            CodeGroups(typed.padEnd(CODE_LENGTH, '·').chunked(4))
            ProblemText(
                when {
                    typo -> stringResource(R.string.code_typo)
                    problem == LockProblem.WrongCode -> stringResource(R.string.code_wrong)
                    problem == LockProblem.Damaged -> stringResource(R.string.damaged)
                    else -> model.message?.let { stringResource(it) }
                },
            )
        }
    }) {
        CodeKeypad(
            onCharacter = {
                typo = false
                if (typed.length < CODE_LENGTH) typed += it
            },
            onDelete = {
                typo = false
                typed = typed.dropLast(1)
            },
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        WideButton(
            stringResource(if (model.isBusy) R.string.unlock_working else R.string.code_open),
            Modifier.padding(ScreenMargin).heightIn(min = 48.dp),
            enabled = typed.length == CODE_LENGTH && !model.isBusy,
        ) {
            when (val parsed = RecoveryCode.parse(typed)) {
                is ParsedCode.Valid -> model.openWithRecoveryCode(parsed.code)
                is ParsedCode.Invalid -> typo = true
            }
        }
    }
}

private const val CODE_LENGTH = 28
