package cardpotli.app.ui

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cardpotli.app.MainActivity
import cardpotli.app.R
import kotlinx.coroutines.flow.drop

val ScreenMargin = 20.dp

/** A page of its own, with its title at the top. What the thumb needs is on the [cloth]. */
@Composable
fun Page(
    job: Any = "page",
    maxWidth: Dp = 520.dp,
    shape: Cloth = Cloth.NONE,
    cloth: @Composable ColumnScope.() -> Unit = {},
    beads: Beads = Beads.None,
    content: @Composable ColumnScope.() -> Unit,
) = ClothPage(job, shape, cloth, beads = beads) { padding ->
    Box(Modifier.fillMaxSize().padding(padding).arrive(16.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = maxWidth).fillMaxSize(), content = content)
    }
}

/** Lets a new page come in from the right, or from the left if [from] is negative. The old one is gone at once. */
@Composable
fun Modifier.arrive(from: Dp): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(stiffness = 700f)) }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationX = (1 - progress.value) * from.toPx()
    }
}

/** The title of a screen. What it says in [quiet], such as a count or a nickname, is lighter and stands beside it. */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, quiet: String = "", actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack == null) ScreenMargin else 12.dp, end = 12.dp),
    Arrangement.spacedBy(4.dp),
    Alignment.CenterVertically,
) {
    if (onBack != null) RoundAction(R.drawable.ic_back, stringResource(R.string.back), onBack)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        buildAnnotatedString {
            append(title)
            if (quiet.isNotEmpty()) withStyle(SpanStyle(muted, fontWeight = FontWeight.Normal)) { append("  $quiet") }
        },
        Modifier.weight(1f).padding(horizontal = if (onBack == null) 0.dp else 4.dp, vertical = 8.dp).semantics { heading() },
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.headlineSmall,
    )
    actions()
}

@Composable
fun ActionIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(icon), label) }
}

/**
 * Draws on an image of its own first. What moves as a whole is then not drawn again for every frame, and a fade can take
 * parts of it away.
 */
fun Modifier.offscreen() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** The surface of a group of rows. */
@Composable
fun Modifier.panel() = background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large).padding(16.dp, 6.dp)

/** An icon on a small round surface, for the corners of a page. */
@Composable
fun RoundAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) = IconButton(onClick) {
    Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape), Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(20.dp))
    }
}

/**
 * A rounded button that gives way a little when it is pressed. A [quiet] one is for the second choice.
 *
 * @param isSmall for a place with little room. It still takes touches on 48 dp
 */
@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    quiet: Boolean = false,
    isSmall: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val hasFocus by touches.collectIsFocusedAsState()
    val press by animateFloatAsState(if (isPressed) 1f else 0f, spring(0.5f, 900f), label = "press")
    val colours = MaterialTheme.colorScheme
    val face = if (quiet || !enabled) colours.surfaceContainerHigh else colours.primary
    val text = when {
        !enabled -> colours.onSurfaceVariant
        quiet -> colours.onSurface
        else -> colours.onPrimary
    }
    Box(
        modifier.heightIn(min = if (isSmall) 48.dp else 52.dp).clickable(touches, null, enabled, role = Role.Button, onClick = onClick)
            .graphicsLayer {
                scaleX = 1 - 0.04f * press
                scaleY = scaleX
            }.drawBehind {
                val inset = if (isSmall) 4.dp.toPx() else 0f
                val area = Size(size.width, size.height - 2 * inset)
                val round = CornerRadius(minOf(area.height / 2, 26.dp.toPx()))
                drawRoundRect(face, Offset(0f, inset), area, round)
                if (hasFocus) drawRoundRect(colours.onSurface, Offset(0f, inset), area, round, Stroke(3.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = if (isSmall) 16.dp else 20.dp, vertical = 10.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) { CompositionLocalProvider(LocalContentColor provides text) { content() } }
    }
}

@Composable
fun WideButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    quiet: Boolean = false,
    isSmall: Boolean = false,
    @DrawableRes icon: Int? = null,
    onClick: () -> Unit,
) = PillButton(onClick, modifier.fillMaxWidth(), enabled, quiet, isSmall) {
    if (icon != null) Icon(painterResource(icon), null, Modifier.size(if (isSmall) 18.dp else 20.dp))
    Text(text, textAlign = TextAlign.Center, style = if (isSmall) MaterialTheme.typography.labelLarge else buttonStyle())
}

@Composable
private fun buttonStyle() = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)

/** Buttons below each other at the foot of a page. */
@Composable
fun ColumnScope.ClothButtons(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = ScreenMargin, end = ScreenMargin, top = 4.dp, bottom = 12.dp),
    Arrangement.spacedBy(10.dp),
    content = content,
)

/** The second choice below a button. */
@Composable
fun LinkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled) { Text(text, style = MaterialTheme.typography.labelLarge) }

/** A problem that screen readers announce as soon as it appears. */
@Composable
fun ProblemText(text: String?, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Center) {
    Text(
        text.orEmpty(),
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = textAlign,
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

/**
 * Our own digit keys. A normal keyboard is another app, which could learn or leak what is typed.
 *
 * @param okIsNext the last key only goes to the next field
 */
@Composable
fun DigitKeypad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
    okEnabled: Boolean = true,
    okIsNext: Boolean = false,
) {
    ConnectedKeyboard("0123456789", onDigit, onDelete, onOk.takeIf { okEnabled })
    // Small phones get smaller keys, so that there is room for what they are typed into.
    val height = (windowHeight().value * if (isLowScreen()) 0.135f else 0.082f).toInt().coerceIn(48, 66)
    Column(modifier.semantics { isSensitiveData = true }) {
        for (row in listOf("123", "456", "789")) Row { for (digit in row) TextKey(digit, onDigit, height) }
        Row {
            Key(stringResource(R.string.key_delete), onDelete, height = height) {
                Icon(painterResource(R.drawable.ic_backspace), null, Modifier.size(26.dp))
            }
            TextKey('0', onDigit, height)
            if (okIsNext) {
                Key(stringResource(R.string.key_next), onOk, height = height) {
                    Icon(painterResource(R.drawable.ic_next), null, Modifier.size(26.dp))
                }
                return@Row
            }
            Key(stringResource(R.string.key_ok), onOk, okEnabled, height) {
                // Turns into a white button as soon as it can be used.
                val colours = MaterialTheme.colorScheme
                val scale by animateFloatAsState(if (okEnabled) 1f else 0f, spring(0.6f, 900f), label = "ok")
                Box(
                    Modifier.size(48.dp).drawBehind { drawCircle(colours.primary, size.minDimension / 2 * scale.coerceAtLeast(0f)) },
                    Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        null,
                        Modifier.size(26.dp),
                        lerp(colours.outline, colours.onPrimary, scale.coerceIn(0f, 1f)),
                    )
                }
            }
        }
    }
}

/** Keys for the 32 characters that a recovery code can contain. */
@Composable
fun CodeKeypad(onCharacter: (Char) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    ConnectedKeyboard(CODE_KEYS.joinToString("") + LAST_CODE_KEYS, onCharacter, onDelete)
    Column(modifier.semantics { isSensitiveData = true }) {
        for (row in CODE_KEYS) Row { for (char in row) TextKey(char, onCharacter, 48) }
        Row {
            for (char in LAST_CODE_KEYS) TextKey(char, onCharacter, 48)
            Key(stringResource(R.string.key_delete), onDelete, height = 48, weight = 3f) {
                Icon(painterResource(R.drawable.ic_backspace), null)
            }
        }
    }
}

@Composable
private fun RowScope.TextKey(char: Char, onKey: (Char) -> Unit, height: Int) =
    Key(char.toString(), { onKey(char) }, height = height) { Text(char.toString(), style = keyStyle) }

@Composable
private fun RowScope.Key(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    height: Int,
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
