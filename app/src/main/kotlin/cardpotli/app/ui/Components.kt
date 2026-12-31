package cardpotli.app.ui

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cardpotli.app.MainActivity
import cardpotli.app.R
import kotlinx.coroutines.flow.drop

val ScreenMargin = 20.dp

/** Keeps content clear of the system bars, and readable on tablets. */
@Composable
fun Page(maxWidth: Dp = 520.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = maxWidth).fillMaxSize(), content = content)
    }
}

/** A page with a keypad below the content, or beside it when the screen is too low for both. */
@Composable
fun KeypadPage(content: @Composable ColumnScope.() -> Unit, keypad: @Composable ColumnScope.() -> Unit) {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    if (height >= 480.dp) {
        Page {
            Column(Modifier.weight(1f), content = content)
            keypad()
        }
    } else {
        Page(maxWidth = 960.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), content = content)
                Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center, content = keypad)
            }
        }
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack == null) ScreenMargin else 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) ActionIcon(R.drawable.ic_back, stringResource(R.string.back), onBack)
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        actions()
    }
}

@Composable
fun ActionIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(icon), label) }
}

@Composable
fun WideButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, shape = MaterialTheme.shapes.small) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** A problem that screen readers announce as soon as it appears. */
@Composable
fun ProblemText(text: String?, modifier: Modifier = Modifier) {
    Text(
        text.orEmpty(),
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

private val CODE_KEYS = listOf("1234567", "890ABCD", "EFGHJKM", "NPQRSTV")
private const val LAST_CODE_KEYS = "WXYZ"

/** Lets a keyboard that is plugged in, or the one of a laptop, press the keys of the keypad on the screen. */
@Composable
private fun ConnectedKeyboard(accepted: String, onCharacter: (Char) -> Unit, onDelete: () -> Unit, onEnter: (() -> Unit)? = null) {
    val activity = LocalActivity.current as? MainActivity ?: return
    val press by rememberUpdatedState { event: KeyEvent ->
        val character = event.unicodeChar.toChar().uppercaseChar()
        val action = when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> onDelete
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> onEnter
            else -> if (character in accepted) ({ onCharacter(character) }) else null
        }
        if (action != null && event.action == KeyEvent.ACTION_DOWN) action()
        action != null
    }
    DisposableEffect(activity) {
        val listener = { event: KeyEvent -> press(event) }
        activity.onKey = listener
        // The next screen may already have put its own keypad here.
        onDispose { if (activity.onKey === listener) activity.onKey = null }
    }
}

/** Our own digit keys. A normal keyboard is another app, which could learn or leak what is typed. */
@Composable
fun DigitKeypad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
    okEnabled: Boolean = true,
) {
    ConnectedKeyboard("0123456789", onDigit, onDelete, onOk.takeIf { okEnabled })
    Column(modifier.semantics { isSensitiveData = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in listOf("123", "456", "789")) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (digit in row) TextKey(digit, onDigit) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Key(stringResource(R.string.key_delete), onDelete) { Icon(painterResource(R.drawable.ic_backspace), null) }
            TextKey('0', onDigit)
            Key(stringResource(R.string.key_ok), onOk, okEnabled) {
                val colours = MaterialTheme.colorScheme
                Icon(painterResource(R.drawable.ic_check), null, tint = if (okEnabled) colours.primary else colours.outline)
            }
        }
    }
}

/** Keys for the 32 characters that a recovery code can contain. */
@Composable
fun CodeKeypad(onCharacter: (Char) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    ConnectedKeyboard(CODE_KEYS.joinToString("") + LAST_CODE_KEYS, onCharacter, onDelete)
    Column(modifier.semantics { isSensitiveData = true }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in CODE_KEYS) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { for (char in row) TextKey(char, onCharacter, 48) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (char in LAST_CODE_KEYS) TextKey(char, onCharacter, 48)
            Key(stringResource(R.string.key_delete), onDelete, height = 48, weight = 3f) {
                Icon(painterResource(R.drawable.ic_backspace), null)
            }
        }
    }
}

@Composable
private fun RowScope.TextKey(char: Char, onKey: (Char) -> Unit, height: Int = 64) =
    Key(char.toString(), { onKey(char) }, height = height) { Text(char.toString(), style = MaterialTheme.typography.headlineSmall) }

@Composable
private fun RowScope.Key(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    height: Int = 64,
    weight: Float = 1f,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    Box(
        Modifier.weight(weight).heightIn(min = height.dp).clip(RoundedCornerShape(16.dp))
            // No press highlight: it stays visible for a moment and would show others what was typed.
            .clickable(null, indication = null, enabled = enabled, role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Restarts the idle timer whenever the text in [state] changes. Android does not count the phone's keyboard as use of the app. */
@Composable
fun CountsAsUse(state: TextFieldState) {
    val activity = LocalActivity.current
    LaunchedEffect(state, activity) { snapshotFlow { state.text }.drop(1).collect { activity?.onUserInteraction() } }
}

/** Asks the user's keyboard not to learn from what is typed. Keyboards may ignore this. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PrivateKeyboard(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    interceptor = { request, next ->
        next.startInputMethod(
            PlatformTextInputMethodRequest { info ->
                request.createInputConnection(info).also {
                    info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            },
        )
    },
    content = content,
)
