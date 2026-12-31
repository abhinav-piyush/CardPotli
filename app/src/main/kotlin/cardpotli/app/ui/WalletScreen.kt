package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.BackupCoverage
import cardpotli.app.CardFace
import cardpotli.app.ClipboardCleaner
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.app.ShownCard
import cardpotli.core.card.Card
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardLock
import kotlinx.coroutines.delay

private const val NOTICE_MS = 2_000L

/** The top and sides of [padding], for a page whose content scrolls behind the cloth. */
internal fun PaddingValues.withoutBottom() = object : PaddingValues by this {
    override fun calculateBottomPadding() = 0.dp
}

internal fun PaddingValues.onlyBottom() = object : PaddingValues {
    override fun calculateTopPadding() = 0.dp
    override fun calculateBottomPadding() = this@onlyBottom.calculateBottomPadding()
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
}

/**
 * The cards in one [category], or all of them when it is null.
 *
 * @param startAt the card to begin with, for example one that was just saved
 */
@Composable
fun WalletScreen(
    model: AppModel,
    faces: List<CardFace>,
    category: String?,
    startAt: String?,
    out: OpenCard,
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onEditCategory: (() -> Unit)?,
    onLock: () -> Unit,
    below: @Composable (Card) -> Unit,
) = Column(Modifier.fillMaxSize().padding(padding.withoutBottom())) {
    val isCarousel = model.look.carousel
    val card = faces.firstOrNull { it.card.id == out.id }?.card
    if (card != null) {
        TopBar(card.title, out::putBack, card.subtitle) { LockAction(onLock) }
    } else {
        TopBar(category ?: stringResource(R.string.my_cards), onBack, if (faces.isEmpty()) "" else faces.size.toString()) {
            if (onEditCategory != null) ActionIcon(R.drawable.ic_card_edit, stringResource(R.string.category_edit), onEditCategory)
            if (faces.size > 1) {
                ActionIcon(
                    if (isCarousel) R.drawable.ic_stack else R.drawable.ic_carousel,
                    stringResource(if (isCarousel) R.string.view_stack else R.string.view_carousel),
                ) { model.changeLook(model.look.copy(carousel = !isCarousel)) }
            }
            LockAction(onLock)
        }
    }
    val belowCard = @Composable { if (card != null) below(card) }
    when {
        faces.isEmpty() -> EmptyWallet(category, padding, onAdd, onEditCategory)

        isCarousel -> CardCarousel(
            faces,
            out,
            padding,
            startAt,
            onFront = { if (!out.isOut) model.shownCard = ShownCard(it, isTurned = false) },
            belowCard,
        )

        else -> CardStack(faces, out, padding, remember { Slide() }, startAt, belowCard)
    }
}

@Composable
internal fun LockAction(onLock: () -> Unit) = ActionIcon(R.drawable.ic_lock, stringResource(R.string.lock_now), onLock)

/** What can be done with the card that is out, and the details that have no room on it. */
@Composable
internal fun BelowCard(model: AppModel, face: CardFace, out: OpenCard, onEdit: () -> Unit, onLockSettings: () -> Unit) = Column {
    val card = face.card
    var asksToDelete by remember { mutableStateOf(false) }
    if (!out.detailsFit) {
        Column(Modifier.padding(vertical = 12.dp).semantics { isSensitiveData = true }) { CardDetails(face, out.secrets) }
    }
    out.secrets?.notes?.ifBlank { null }?.let {
        Column(Modifier.padding(vertical = 8.dp).semantics { isSensitiveData = true }, Arrangement.spacedBy(2.dp)) {
            FieldLabel(R.string.notes)
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }
    }
    model.message?.let { ProblemText(stringResource(it), Modifier.fillMaxWidth().padding(vertical = 8.dp), TextAlign.Start) }
    CardAction(R.drawable.ic_card_edit, stringResource(R.string.edit), opensPage = true, onClick = onEdit)
    PinSwitch(card.pinned, !model.isBusy) { model.setPinned(card.id, it) }
    CardAction(
        R.drawable.ic_card_own_lock,
        stringResource(R.string.own_lock),
        value = stringResource(
            when (card.lock) {
                null -> R.string.off
                CardLock.PIN -> R.string.own_lock_pin
                CardLock.PASSWORD -> R.string.own_lock_password
            },
        ),
        opensPage = true,
        onClick = onLockSettings,
    )
    CardAction(R.drawable.ic_card_delete, stringResource(R.string.delete), MaterialTheme.colorScheme.error, enabled = !model.isBusy) {
        asksToDelete = true
    }
    if (asksToDelete) DeleteDialog(model, card, onDismiss = { asksToDelete = false })
}

private val rowPadding = Modifier.fillMaxWidth().heightIn(min = 52.dp)

@Composable
private fun CardAction(
    @DrawableRes icon: Int,
    label: String,
    colour: Color = MaterialTheme.colorScheme.onSurface,
    value: String? = null,
    enabled: Boolean = true,
    opensPage: Boolean = false,
    onClick: () -> Unit,
) = Row(
    Modifier.clickable(enabled, role = Role.Button, onClick = onClick).then(rowPadding),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(22.dp), colour)
    Text(label, Modifier.weight(1f), color = colour, style = MaterialTheme.typography.bodyLarge)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (value != null) Text(value, color = muted, style = MaterialTheme.typography.bodyMedium)
    if (opensPage) Icon(painterResource(R.drawable.ic_next), null, Modifier.size(18.dp), muted)
}

@Composable
private fun PinSwitch(isPinned: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.toggleable(isPinned, enabled = enabled, role = Role.Switch, onValueChange = onChange).then(rowPadding),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_card_pin), null, Modifier.size(22.dp))
    Text(stringResource(R.string.pin_top), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(isPinned, onCheckedChange = null, enabled = enabled)
}

@Composable
private fun DeleteDialog(model: AppModel, card: Card, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.delete_title)) },
    text = {
        val backup = when (model.backupCoverage) {
            BackupCoverage.NONE -> R.string.delete_no_backup
            BackupCoverage.OUTDATED -> R.string.delete_old_backup
            BackupCoverage.CURRENT -> R.string.delete_in_backup
        }
        Text(
            stringResource(R.string.delete_text, card.fullName, card.lastFour) + " " + stringResource(backup),
            style = MaterialTheme.typography.bodyLarge,
        )
    },
    confirmButton = {
        TextButton({
            onDismiss()
            model.delete(card.id) {}
        }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)

/** What the cloth holds while a card is out: copying and showing, or the keys for the card's own lock. */
@Composable
internal fun ClothForCard(model: AppModel, card: Card, out: OpenCard, entry: PinEntry) {
    if (!out.needsItsLock(card)) return CardButtons(card, out)
    val secondsLeft = secondsUntil((out.problem as? LockProblem.MustWait)?.untilUptime)
    val haptics = LocalHapticFeedback.current
    val potli = LocalPotli.current
    LaunchedEffect(out.problem) {
        if (out.problem is LockProblem.WrongPin || out.problem is LockProblem.WrongPassword) {
            haptics.performHapticFeedback(HapticFeedbackType.Reject)
            potli.refuse()
        }
    }
    val onOpened = { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    var hasForgotten by remember(card.id) { mutableStateOf(false) }
    val working = if (model.isBusy) stringResource(R.string.unlock_working) else null
    val problem = lockProblemText(out.problem, secondsLeft)
    val isPin = card.lock == CardLock.PIN
    val title = stringResource(if (isPin) R.string.card_pin_enter else R.string.card_password_enter)
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.padding(top = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        LockNote(problem, working, secondsLeft)
        if (isPin) {
            val canType = secondsLeft == 0L && !model.isBusy
            DigitKeypad(
                onDigit = { if (canType) entry.add(it) },
                onDelete = { if (canType) entry.deleteLast() },
                onOk = { if (entry.isLongEnough) out.unlock(card, entry.take(), onOpened) },
                modifier = Modifier.padding(horizontal = 28.dp),
                okEnabled = canType && entry.isLongEnough,
            )
        } else {
            val password = remember(card.id) { PasswordEntry() }
            val canSubmit = secondsLeft == 0L && !model.isBusy && !password.isEmpty
            val submit = { if (canSubmit && !password.isEmpty) out.unlock(card, password.take(), onOpened) }
            Column(Modifier.padding(horizontal = ScreenMargin), Arrangement.spacedBy(12.dp)) {
                PasswordBox(password, R.string.card_password, isError = out.problem is LockProblem.WrongPassword, onDone = submit)
                WideButton(stringResource(R.string.code_open), enabled = canSubmit, onClick = submit)
            }
        }
        LinkButton(stringResource(if (isPin) R.string.card_pin_forgotten else R.string.card_password_forgotten)) { hasForgotten = true }
    }
    if (hasForgotten) ForgottenDialog(model, card) { hasForgotten = false }
}

/** Nobody can open the card without its own PIN or password, so it can only be deleted and added again. */
@Composable
private fun ForgottenDialog(model: AppModel, card: Card, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.card_lock_forgotten_title)) },
    text = {
        Text(
            stringResource(R.string.card_lock_forgotten_text),
            Modifier.verticalScroll(rememberScrollState()),
            style = MaterialTheme.typography.bodyLarge,
        )
    },
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.keep_card)) } },
    dismissButton = {
        TextButton({
            onDismiss()
            model.delete(card.id) {}
        }) { Text(stringResource(R.string.delete_card), color = MaterialTheme.colorScheme.error) }
    },
)

@Composable
private fun CardButtons(card: Card, out: OpenCard) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var isCopied by remember(card.id) { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        delay(NOTICE_MS)
        isCopied = false
    }
    val numberLabel = stringResource(R.string.number)
    val isShown = out.secrets != null
    val copy = @Composable { modifier: Modifier ->
        WideButton(
            stringResource(if (isCopied) R.string.copied else R.string.copy_number),
            modifier.semantics { if (isCopied) liveRegion = LiveRegionMode.Polite },
            icon = if (isCopied) R.drawable.ic_check else R.drawable.ic_card_copy,
        ) {
            out.withNumber(card) {
                ClipboardCleaner.copy(context, numberLabel, it)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                isCopied = true
            }
        }
    }
    val show = @Composable { modifier: Modifier ->
        WideButton(
            stringResource(if (isShown) R.string.hide else R.string.show),
            modifier,
            quiet = true,
            icon = if (isShown) R.drawable.ic_card_hide else R.drawable.ic_card_show,
        ) { if (isShown) out.hide() else out.show(card) }
    }
    if (isLowScreen() || LocalDensity.current.fontScale > 1.3f) {
        Column(Modifier.padding(start = ScreenMargin, end = ScreenMargin, bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
            copy(Modifier)
            show(Modifier)
        }
    } else {
        Row(
            Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = 6.dp, bottom = 16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            copy(Modifier.weight(1.55f))
            show(Modifier.weight(1f))
        }
    }
}

/** Three cards that look out of the potli, and one button. */
@Composable
private fun EmptyWallet(category: String?, padding: PaddingValues, onAdd: () -> Unit, onEditCategory: (() -> Unit)?) = Column(
    Modifier.fillMaxSize().padding(padding.onlyBottom()).verticalScroll(rememberScrollState())
        .padding(horizontal = 32.dp, vertical = 24.dp),
    Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
) {
    if (category == null) CardFan(Modifier.padding(bottom = 20.dp))
    Text(
        if (category == null) stringResource(R.string.no_cards) else stringResource(R.string.no_cards_in, category),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    if (category == null) {
        Text(
            stringResource(R.string.no_cards_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
    val button = Modifier.padding(top = 12.dp).widthIn(max = 280.dp)
    if (category == null) {
        WideButton(stringResource(R.string.add_card), button, icon = R.drawable.ic_add, onClick = onAdd)
    } else if (onEditCategory != null) {
        WideButton(stringResource(R.string.category_choose_cards), button, onClick = onEditCategory)
    }
}

/** A few card designs fanned out like a hand of cards. */
@Composable
internal fun CardFan(modifier: Modifier = Modifier) = Box(modifier.width(230.dp).heightIn(min = 120.dp), Alignment.Center) {
    for ((index, colour) in listOf(CardColour.WINE, CardColour.BLUE, CardColour.GREEN).withIndex()) {
        CardPicture(
            colour,
            Modifier.offset(x = 34.dp * (index - 1), y = 6.dp * (index - 1) * (index - 1)).rotate(9f * (index - 1)).width(150.dp),
        )
    }
}
