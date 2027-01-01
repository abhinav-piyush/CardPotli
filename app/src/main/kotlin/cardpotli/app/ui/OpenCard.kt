package cardpotli.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.LockProblem
import cardpotli.app.ShownCard
import cardpotli.core.card.Card
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.OpenedCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private const val SHOWN_FOR_SECONDS = 30

/** How far a card tilts under the finger, in degrees. */
private const val MOST_TILT = 7f

/** The card that the user took out of the wallet, and what is shown of it. Its details are forgotten when it goes back. */
@Stable
class OpenCard internal constructor(private val model: AppModel, private val scope: CoroutineScope) {
    /** Runs an action after the second password, if that is needed. */
    internal var gate: (() -> Unit) -> Unit = { it() }

    var id by mutableStateOf<String?>(null)
        private set

    /** The card that was out last, while it finds its way back. */
    var lastId by mutableStateOf<String?>(null)
        private set

    var secrets by mutableStateOf<CardSecrets?>(null)
        private set

    /** Set while a card with its own lock is open. */
    var opened by mutableStateOf<OpenedCard?>(null)
        private set

    /** What was wrong with the last try to open the card's own lock. */
    var problem by mutableStateOf<LockProblem?>(null)
        private set

    /** The time until the details are hidden, from 1 to 0. */
    internal var timeLeft by mutableFloatStateOf(1f)
    internal var detailsFit by mutableStateOf(true)

    val isOut get() = id != null

    fun needsItsLock(card: Card) = card.lock != null && opened == null

    /** Takes a card out. With its own lock, it stays face up until that is open. */
    fun take(card: Card) = if (card.lock == null) lift(card) else gate { lift(card) }

    /** @param stillOpened set if the card's own lock was opened just before, and the card only comes back from a form */
    internal fun lift(card: Card, stillOpened: OpenedCard? = null) {
        forget()
        id = card.id
        lastId = card.id
        opened = stillOpened
        if (needsItsLock(card)) scope.launch { problem = model.cardWait(card.id) }
    }

    fun putBack() {
        forget()
        id = null
    }

    /** Opens the card's own lock. [secret] is wiped by the model. */
    fun unlock(card: Card, secret: ByteArray, onOpened: () -> Unit) = model.openCard(card.id, secret) { result, failure ->
        if (id == card.id) {
            problem = failure
            opened = result
            secrets = result?.secrets
            if (result != null) onOpened()
        }
    }

    fun show(card: Card) = gate {
        scope.launch {
            val read = model.secrets(card.id)
            if (id == card.id) secrets = read
        }
    }

    /** A card with its own lock closes again, so that it asks every time. */
    fun hide() {
        secrets = null
        opened = null
    }

    fun withNumber(card: Card, use: (String) -> Unit) = gate {
        scope.launch { (secrets ?: opened?.secrets ?: model.secrets(card.id))?.number?.let(use) }
    }

    private fun forget() {
        hide()
        problem = null
        detailsFit = true
    }
}

@Composable
fun rememberOpenCard(model: AppModel, state: AppState.Open): OpenCard {
    val scope = rememberCoroutineScope()
    val out = remember(model) { OpenCard(model, scope) }
    out.gate = rememberSecretsGate(model, state)
    // Deleted, or gone after a restore.
    LaunchedEffect(state.faces) { if (out.isOut && state.faces.none { it.card.id == out.id }) out.putBack() }
    LaunchedEffect(out.secrets) {
        if (out.secrets == null) return@LaunchedEffect
        // Counts real time, because animations can be turned off.
        repeat(SHOWN_FOR_SECONDS * 4) {
            out.timeLeft = 1 - it / (SHOWN_FOR_SECONDS * 4f)
            delay(250)
        }
        out.hide()
    }
    DisposableEffect(out.id) {
        model.shownCard = out.id?.let { ShownCard(it, isTurned = true) }
        onDispose { model.shownCard = null }
    }
    return out
}

/**
 * A card that turns over in 3D. Both sides are kept ready while it is turned, so nothing has to be built halfway, but
 * the hidden one is neither drawn, read aloud nor tapped.
 */
@Composable
internal fun TurningCard(isTurned: Boolean, touches: InteractionSource, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (isTurned) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = 190f), label = "turn")
    val showsBack by remember { derivedStateOf { angle > 90f } }
    val isPressed by touches.collectIsPressedAsState()
    val press by animateFloatAsState(if (isPressed) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    val hasFocus by touches.collectIsFocusedAsState()
    // Where the finger pushes the card down, which makes it tilt.
    var finger by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(touches) { touches.interactions.collect { if (it is PressInteraction.Press) finger = it.pressPosition } }
    Box(
        Modifier.graphicsLayer {
            val tilt = press * MOST_TILT
            rotationY = angle + tilt * (finger.x / size.width * 2 - 1).coerceIn(-1f, 1f)
            rotationX = -tilt * (finger.y / size.height * 2 - 1).coerceIn(-1f, 1f)
            // The unit is 72 pixels. This is as strong as looking from three card widths away.
            cameraDistance = 3 * size.width / 72
            // The near edge would otherwise swell past the screen margin.
            scaleX = (1 - 0.03f * press) * (1 - 0.06f * sin(angle * PI.toFloat() / 180))
            scaleY = scaleX
        }.then(if (hasFocus) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, MaterialTheme.shapes.medium) else Modifier),
    ) {
        if (isTurned || showsBack) Box(Modifier.placedIf { showsBack }.graphicsLayer { scaleX = -1f }) { back() }
        Box(Modifier.placedIf { !showsBack }) { front() }
    }
}

private fun Modifier.placedIf(isVisible: () -> Boolean) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (isVisible()) placeable.place(0, 0) }
}
