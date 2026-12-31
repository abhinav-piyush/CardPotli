package cardpotli.app.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.R
import cardpotli.app.ShownCard
import cardpotli.core.card.CardSecrets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HIDE_AFTER_MS = 30_000L

/** After this many turned cards the hints have done their work. */
private const val TURNS_TO_LEARN = 3

/**
 * The cards in one [category], or all of them when it is null.
 *
 * @param startAt the card to show first, for example after it was found in Search
 * @param startTurned whether its back is up, without the details that need Show
 */
@Composable
fun WalletScreen(
    model: AppModel,
    state: AppState.Open,
    category: String?,
    startAt: String?,
    startTurned: Boolean,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onShowAll: () -> Unit,
    onBackup: () -> Unit,
) {
    val faces = remember(state.faces, category) { state.faces.filter { category == null || it.card.category == category } }
    if (faces.isEmpty()) return EmptyWallet(category, onAdd, onShowAll)

    // The pager asks for the size and the keys at different moments, and both must come from the same list.
    val latest by rememberUpdatedState(faces)
    val pager = rememberPagerState(faces.indexOfFirst { it.card.id == startAt }.coerceAtLeast(0)) { latest.size }
    // Taken from the last layout, because page numbers are out of step with the list for a moment after it changes.
    val frontId by remember(pager) {
        derivedStateOf { pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == pager.currentPage }?.key }
    }
    val front = faces.firstOrNull { it.card.id == frontId } ?: faces[pager.currentPage.coerceAtMost(faces.lastIndex)]
    val id = front.card.id

    // Forgotten as soon as another card comes to the front. The secrets are also forgotten when the card is turned back.
    // Only once, so that the card does not turn by itself when the user swipes back to it.
    val turnFirst = remember { booleanArrayOf(startTurned && id == startAt) }
    var isTurned by remember(id) { mutableStateOf(turnFirst[0]).also { turnFirst[0] = false } }
    DisposableEffect(id, isTurned) {
        model.shownCard = ShownCard(id, isTurned)
        onDispose { model.shownCard = null }
    }
    var secrets by remember(id, isTurned) { mutableStateOf<CardSecrets?>(null) }
    var detailsFit by remember(id) { mutableStateOf(true) }
    LaunchedEffect(secrets) {
        if (secrets != null) {
            delay(HIDE_AFTER_MS)
            secrets = null
        }
    }

    val scope = rememberCoroutineScope()
    val gate = rememberSecretsGate(model, state)
    val preferences = LocalContext.current.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var turns by remember { mutableIntStateOf(preferences.getInt("turns", 0)) }
    val isCarousel = model.look.carousel

    fun show() {
        if (secrets != null) secrets = null else gate { scope.launch { secrets = model.secrets(id) } }
    }

    val deck: @Composable (Dp, Dp) -> Unit = { width, maxHeight ->
        Deck(pager, isCarousel, width, maxHeight, keyOf = { latest[it].card.id }) { page ->
            val face = faces[page]
            val isFront = face.card.id == id
            WalletCard(
                face,
                isTurned = isFront && isTurned,
                secrets = if (isFront) secrets else null,
                onTap = {
                    if (isFront) {
                        isTurned = !isTurned
                        if (isTurned && turns < TURNS_TO_LEARN) preferences.edit { putInt("turns", ++turns) }
                    } else if (isCarousel) {
                        scope.launch { pager.animateScrollToPage(page) }
                    }
                },
                onShow = ::show,
                onFit = { if (isFront) detailsFit = it },
                modifier = if (isFront) Modifier.stepActions(pager) else Modifier.clearAndSetSemantics {},
            )
        }
    }
    val title = @Composable {
        val hint = if (category == null) model.backupHint(faces.size) else null
        WalletTitle(category, faces.size, hint, isCarousel, onShowAll, onBackup) {
            model.changeLook(model.look.copy(carousel = !isCarousel))
        }
    }
    val below: @Composable (Modifier) -> Unit = {
        AnimatedContent(
            isTurned,
            it.fillMaxWidth().padding(start = ScreenMargin, end = ScreenMargin, bottom = 16.dp),
            { fadeIn() togetherWith fadeOut() },
        ) { turned ->
            if (turned) {
                // When the card is turned back this fades out without the secrets, which are gone by then.
                TurnedCard(model, front, secrets, detailsFit, gate, onEdit = { onEdit(id) })
            } else if (turns < TURNS_TO_LEARN) {
                Hints(isCarousel, canSwipe = faces.size > 1)
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = this
        if (maxWidth < 560.dp || maxHeight > maxWidth) {
            val page = rememberScrollState()
            Column(Modifier.verticalScroll(page).heightIn(min = maxHeight)) {
                title()
                // On a tall screen the cards move down a little, closer to the thumb.
                Spacer(Modifier.height(((room.maxHeight - 520.dp) * 0.2f).coerceIn(8.dp, 48.dp)))
                deck(room.maxWidth, Dp.Infinity)
                // Swiping also works in the free space below the card, unless the page itself has to scroll.
                val swipe = Modifier.swipes(pager, isCarousel, enabled = page.maxValue == 0)
                below(swipe)
                Spacer(Modifier.weight(1f).fillMaxWidth().then(swipe))
            }
        } else {
            Row(Modifier.fillMaxSize().clipToBounds()) {
                val width = room.maxWidth * 0.54f
                deck(width, room.maxHeight)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    title()
                    below(Modifier)
                }
            }
        }
    }
}

@Composable
private fun WalletTitle(
    category: String?,
    count: Int,
    @StringRes backupHint: Int?,
    isCarousel: Boolean,
    onShowAll: () -> Unit,
    onBackup: () -> Unit,
    onSwitch: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().padding(start = ScreenMargin, top = 12.dp, end = 16.dp),
    Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(
            category ?: stringResource(R.string.my_cards),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            pluralStringResource(if (category == null) R.plurals.cards_in_wallet else R.plurals.cards_in_category, count, count),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (category != null) ShowAllButton(onShowAll)
        if (backupHint != null) TextButton(onBackup, contentPadding = PaddingValues(0.dp)) { Text(stringResource(backupHint)) }
    }
    FilledTonalIconButton(onSwitch, Modifier.size(48.dp), shape = MaterialTheme.shapes.small) {
        Icon(
            painterResource(if (isCarousel) R.drawable.ic_stack else R.drawable.ic_carousel),
            stringResource(if (isCarousel) R.string.view_stack else R.string.view_carousel),
        )
    }
}

@Composable
private fun ShowAllButton(onClick: () -> Unit) =
    TextButton(onClick, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.show_all)) }

@Composable
private fun Hints(isCarousel: Boolean, canSwipe: Boolean) = Column(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterHorizontally,
) {
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_card_turn), null, Modifier.size(18.dp), colour)
        Text(stringResource(R.string.turn_hint), color = colour, style = style)
    }
    if (canSwipe) {
        val hint = if (isCarousel) R.string.swipe_hint_carousel else R.string.swipe_hint_stack
        Text(stringResource(hint), color = colour, style = style, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyWallet(category: String?, onAdd: () -> Unit, onShowAll: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
    Arrangement.spacedBy(8.dp, BiasAlignment.Vertical(-0.3f)),
    Alignment.CenterHorizontally,
) {
    val colours = MaterialTheme.colorScheme
    Icon(
        painterResource(R.drawable.ic_wallet),
        null,
        Modifier.background(colours.primaryContainer, MaterialTheme.shapes.extraLarge).padding(20.dp).size(36.dp),
        colours.primary,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        if (category == null) stringResource(R.string.no_cards) else stringResource(R.string.no_cards_in, category),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(if (category == null) R.string.no_cards_hint else R.string.no_cards_in_hint),
        color = colours.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    if (category == null) {
        WideButton(stringResource(R.string.add_card), Modifier.padding(top = 16.dp).widthIn(max = 320.dp), onClick = onAdd)
    } else {
        ShowAllButton(onShowAll)
    }
}
