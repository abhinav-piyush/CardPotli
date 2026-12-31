package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.BackupCoverage
import cardpotli.app.CardFace
import cardpotli.app.ClipboardCleaner
import cardpotli.app.R
import cardpotli.core.card.CardExpiry
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.ExpiryStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

private const val NOTICE_MS = 5_000L

/** One card of the deck. Tapping it turns it over. */
@Composable
internal fun WalletCard(
    face: CardFace,
    isTurned: Boolean,
    secrets: CardSecrets?,
    onTap: () -> Unit,
    onShow: () -> Unit,
    onFit: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presses = remember { MutableInteractionSource() }
    val label = stringResource(if (isTurned) R.string.turn_back else R.string.turn_over)
    // The area that reacts does not turn with the card: edge on, the card would be too thin to hit.
    Box(modifier.clickable(presses, indication = null, onClickLabel = label, onClick = onTap)) {
        TurningCard(
            isTurned,
            presses,
            front = { CardFront(face.card, status = face.status) },
            back = { CardBack(face, secrets, onShow, onFit) },
        )
    }
}

internal val CardFace.status get() = expiry?.let { CardExpiry.status(it, LocalDate.now()) } ?: ExpiryStatus.VALID

/**
 * A card that turns over in 3D when it is tapped. Both sides are kept ready while it is turned, so
 * nothing has to be built halfway, but the hidden one is neither drawn, read aloud nor tapped.
 */
@Composable
private fun TurningCard(isTurned: Boolean, touches: InteractionSource, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (isTurned) 180f else 0f, spring(dampingRatio = 0.82f, stiffness = 130f), label = "turn")
    val showsBack by remember { derivedStateOf { angle > 90f } }
    val isPressed by touches.collectIsPressedAsState()
    val press by animateFloatAsState(if (isPressed) 0.98f else 1f, label = "press")
    val hasFocus by touches.collectIsFocusedAsState()
    val colours = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val shadow = if (colours.background.luminance() < 0.5f) {
        Modifier
    } else {
        Modifier.dropShadow(
            shape,
            Shadow(28.dp, colours.onBackground, offset = DpOffset(0.dp, 12.dp), alpha = 0.16f),
        )
    }
    Box(
        Modifier.graphicsLayer {
            rotationY = angle
            // The unit is 72 pixels. This is as strong as looking from three card widths away.
            cameraDistance = 3 * size.width / 72
            // The near edge would otherwise swell past the screen margin.
            scaleX = press * (1 - 0.06f * sin(angle * PI.toFloat() / 180))
            scaleY = scaleX
        }.then(shadow).then(if (hasFocus) Modifier.border(3.dp, colours.primary, shape) else Modifier),
    ) {
        if (isTurned || showsBack) Box(Modifier.placedIf { showsBack }.graphicsLayer { scaleX = -1f }) { back() }
        Box(Modifier.placedIf { !showsBack }) { front() }
    }
}

private fun Modifier.placedIf(isVisible: () -> Boolean) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (isVisible()) placeable.place(0, 0) }
}

/** What can be done with the turned card, and the details that have no room on it. */
@Composable
internal fun TurnedCard(
    model: AppModel,
    face: CardFace,
    secrets: CardSecrets?,
    detailsFit: Boolean,
    gate: (() -> Unit) -> Unit,
    onEdit: () -> Unit,
) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
    val card = face.card
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isCopied by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        delay(NOTICE_MS)
        isCopied = false
    }

    if (!detailsFit) {
        Panel {
            Text(card.fullName, style = MaterialTheme.typography.titleMedium)
            CardDetails(face, secrets)
        }
    }
    // Large text needs the width of two columns for its longest words.
    FlowRow(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(4.dp),
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 4,
    ) {
        val item = Modifier.weight(1f)
        val numberLabel = stringResource(R.string.number)
        Action(R.drawable.ic_card_copy, stringResource(R.string.copy_number), item) {
            gate {
                scope.launch {
                    ClipboardCleaner.copy(context, numberLabel, (secrets ?: model.secrets(card.id))?.number ?: return@launch)
                    isCopied = true
                }
            }
        }
        Action(R.drawable.ic_card_edit, stringResource(R.string.edit), item) { gate(onEdit) }
        val pin = if (card.pinned) R.string.unpin else R.string.pin_top
        Action(R.drawable.ic_card_pin, stringResource(pin), item, enabled = !model.isBusy) { model.setPinned(card.id, !card.pinned) }
        Action(R.drawable.ic_card_delete, stringResource(R.string.delete), item, MaterialTheme.colorScheme.error, !model.isBusy) {
            asksToDelete = true
        }
    }
    model.message?.let { ProblemText(stringResource(it), Modifier.fillMaxWidth()) }
    val notice = if (isCopied) {
        R.string.copied
    } else if (secrets != null) {
        R.string.hides_soon
    } else {
        null
    }
    Text(
        notice?.let { stringResource(it) }.orEmpty(),
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
    secrets?.notes?.ifBlank { null }?.let {
        Panel {
            Text(
                stringResource(R.string.notes),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (asksToDelete) {
        AlertDialog(
            onDismissRequest = { asksToDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                val backup = when (model.backupCoverage) {
                    BackupCoverage.NONE -> R.string.delete_no_backup
                    BackupCoverage.OUTDATED -> R.string.delete_old_backup
                    BackupCoverage.CURRENT -> R.string.delete_in_backup
                }
                Text(stringResource(R.string.delete_text, card.fullName, card.lastFour) + " " + stringResource(backup))
            },
            confirmButton = {
                TextButton({
                    asksToDelete = false
                    model.delete(card.id) {}
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(16.dp)
        .semantics { isSensitiveData = true },
    Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
private fun Action(
    @DrawableRes icon: Int,
    label: String,
    modifier: Modifier,
    colour: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = Column(
    modifier.clip(MaterialTheme.shapes.extraSmall).clickable(enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 12.dp),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterHorizontally,
) {
    Icon(painterResource(icon), null, Modifier.size(24.dp), colour)
    Text(label, color = colour, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
}
