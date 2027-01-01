package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

/** Lets a list fade out above the bar, where the last of its [padding] begins. */
internal fun Modifier.fadesAbove(padding: PaddingValues) = offscreen().drawWithContent {
    drawContent()
    val end = size.height - padding.calculateBottomPadding().toPx() + 12.dp.toPx()
    val start = end - 30.dp.toPx()
    val fade = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), start, end)
    drawRect(fade, Offset(0f, start), Size(size.width, size.height - start), blendMode = BlendMode.DstIn)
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
    onHint: (() -> Unit)?,
    onLock: () -> Unit,
    below: @Composable (Card) -> Unit,
) = Column(Modifier.fillMaxSize().padding(padding.withoutBottom())) {
    val isCarousel = model.look.carousel
    val card = faces.firstOrNull { it.card.id == out.id }?.card
    if (card != null) {
        Header(card.title, card.subtitle, onLock, out::putBack)
    } else {
        Header(
            category ?: stringResource(R.string.my_cards),
            when {
                faces.isEmpty() -> ""
                category == null -> pluralStringResource(R.plurals.cards_in_potli, faces.size, faces.size)
                else -> pluralStringResource(R.plurals.category_cards, faces.size, faces.size)
            },
            onLock,
            onBack,
            afterSubtitle = { if (onHint != null && faces.isNotEmpty()) HintButton(onHint) },
        ) {
            if (onEditCategory != null) RoundAction(R.drawable.ic_card_edit, stringResource(R.string.category_edit), onEditCategory)
            if (faces.size > 1) ViewSwitch(isCarousel) { model.changeLook(model.look.copy(carousel = !isCarousel)) }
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
internal fun LockAction(onLock: () -> Unit) = RoundAction(R.drawable.ic_lock, stringResource(R.string.lock_now), onLock)

/** Both ways to look at the cards, with a mark on the one in use. A tap anywhere changes to the other one. */
@Composable
private fun ViewSwitch(isCarousel: Boolean, onChange: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val place by animateFloatAsState(if (isCarousel) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 500f), label = "view")
    val label = stringResource(if (isCarousel) R.string.view_stack else R.string.view_carousel)
    val isLeftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    Row(
        Modifier.clickable(null, null, role = Role.Button, onClick = onChange).semantics { contentDescription = label }
            .size(84.dp, 48.dp).drawBehind {
                val inset = 5.dp.toPx()
                val edge = 3.dp.toPx()
                val height = size.height - 2 * inset
                drawRoundRect(colours.surfaceContainerLow, Offset(0f, inset), Size(size.width, height), CornerRadius(height / 2))
                val mark = Size(size.width / 2 - edge, height - 2 * edge)
                val left = edge + (if (isLeftToRight) place else 1 - place) * mark.width
                drawRoundRect(colours.primary, Offset(left, inset + edge), mark, CornerRadius(mark.height / 2))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((index, icon) in listOf(R.drawable.ic_stack, R.drawable.ic_carousel).withIndex()) {
            val isOn = (index == 1) == isCarousel
            Box(Modifier.weight(1f), Alignment.Center) {
                Icon(painterResource(icon), null, Modifier.size(19.dp), if (isOn) colours.onPrimary else colours.onSurfaceVariant)
            }
        }
    }
}

/** A small i that shows the [GestureHint] again. Android gives it a larger area for touches than one can see. */
@Composable
private fun HintButton(onClick: () -> Unit) = Box(
    Modifier.padding(start = 6.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).size(24.dp),
    Alignment.Center,
) {
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    Icon(painterResource(R.drawable.ic_info), stringResource(R.string.hint_show), Modifier.size(16.dp), colour)
}

/** Says how to move through the cards and how to open one. */
@Composable
internal fun GestureHint(isVisible: Boolean, isCarousel: Boolean) = AnimatedVisibility(
    isVisible,
    Modifier.fillMaxWidth(),
    enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Row(
            Modifier.background(colours.surfaceBright.copy(alpha = 0.9f), CircleShape).height(IntrinsicSize.Min)
                .padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(10.dp),
            Alignment.CenterVertically,
        ) {
            val text = @Composable { label: Int ->
                Text(stringResource(label), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium)
            }
            text(if (isCarousel) R.string.hint_swipe_sideways else R.string.hint_swipe_up)
            Box(Modifier.fillMaxHeight().width(1.dp).background(colours.outline.copy(alpha = 0.5f)))
            text(R.string.hint_tap)
        }
    }
}

/** What can be done with the card that is out, and the details that have no room on it. */
@Composable
internal fun BelowCard(model: AppModel, face: CardFace, out: OpenCard, onEdit: () -> Unit, onLockSettings: () -> Unit) = Column {
    val card = face.card
    var asksToDelete by remember { mutableStateOf(false) }
    val notes = out.secrets?.notes?.ifBlank { null }
    if (!out.detailsFit || notes != null) {
        Column(
            Modifier.padding(bottom = 16.dp).fillMaxWidth().panel().padding(vertical = 10.dp)
                .semantics { isSensitiveData = true },
            Arrangement.spacedBy(12.dp),
        ) {
            if (!out.detailsFit) CardDetails(face, out.secrets)
            if (notes != null) {
                Column {
                    FieldLabel(R.string.notes)
                    Text(notes, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    model.message?.let { ProblemText(stringResource(it), Modifier.fillMaxWidth().padding(bottom = 12.dp), TextAlign.Start) }
    val isFree = !model.isBusy
    val lock = stringResource(
        when (card.lock) {
            null -> R.string.off
            CardLock.PIN -> R.string.own_lock_pin
            CardLock.PASSWORD -> R.string.own_lock_password
        },
    )
    val actions = listOf<@Composable (Modifier) -> Unit>(
        { QuickAction(R.drawable.ic_card_edit, R.string.edit, it.clickable(role = Role.Button, onClick = onEdit)) },
        { modifier ->
            val toggle = modifier.toggleable(card.pinned, isFree, Role.Switch) { model.setPinned(card.id, it) }
            QuickAction(R.drawable.ic_card_pin, R.string.pin_top, toggle, isOn = card.pinned)
        },
        {
            val open = it.clickable(role = Role.Button, onClick = onLockSettings).semantics { stateDescription = lock }
            QuickAction(R.drawable.ic_card_own_lock, R.string.own_lock, open, isOn = card.lock != null)
        },
        {
            val delete = it.clickable(isFree, role = Role.Button) { asksToDelete = true }
            QuickAction(R.drawable.ic_card_delete, R.string.delete, delete, MaterialTheme.colorScheme.error)
        },
    )
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
    Tiles(actions, 4.dp, { columns }) { action, modifier -> action(modifier.clip(MaterialTheme.shapes.large)) }
    if (asksToDelete) DeleteDialog(model, card, onDismiss = { asksToDelete = false })
}

/** A round button with its name below. It is filled while it [isOn]. */
@Composable
private fun QuickAction(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    modifier: Modifier,
    colour: Color = MaterialTheme.colorScheme.onSurface,
    isOn: Boolean = false,
) = Column(modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.size(50.dp).background(if (isOn) colours.primary else colours.surfaceContainerLow, CircleShape), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), if (isOn) colours.onPrimary else colour)
    }
    Text(stringResource(label), color = colour, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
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
            isSmall = true,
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
            isSmall = true,
            icon = if (isShown) R.drawable.ic_card_hide else R.drawable.ic_card_show,
        ) { if (isShown) out.hide() else out.show(card) }
    }
    if (isLowScreen() || LocalDensity.current.fontScale > 1.3f) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            copy(Modifier)
            show(Modifier)
        }
    } else {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
            copy(Modifier.weight(1.3f))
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
