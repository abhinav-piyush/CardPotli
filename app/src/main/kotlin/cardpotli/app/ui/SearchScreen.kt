package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardLimits
import cardpotli.core.card.CardSearch

/** The cards that match what is typed in the field on the cloth. They look and work as in the wallet. */
@Composable
fun SearchScreen(
    faces: List<CardFace>,
    input: TextFieldState,
    out: OpenCard,
    padding: PaddingValues,
    onLock: () -> Unit,
    below: @Composable (Card) -> Unit,
) = Column(Modifier.fillMaxSize().padding(padding.withoutBottom())) {
    val query = input.text.toString()
    val found = remember(faces, query) {
        val search = CardSearch(query)
        faces.filter { search.matches(it.card) }
    }
    val slide = remember { Slide() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(query) { slide.jumpTo(0f) }
    LaunchedEffect(slide.isScrollInProgress, out.id) { if (slide.isScrollInProgress || out.isOut) keyboard?.hide() }

    val card = faces.firstOrNull { it.card.id == out.id }?.card
    if (card != null) {
        TopBar(card.title, out::putBack, card.subtitle) { LockAction(onLock) }
    } else {
        Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            TopBar(stringResource(R.string.tab_search), quiet = if (query.isBlank()) "" else found.size.toString()) { LockAction(onLock) }
        }
    }
    if (found.isEmpty()) {
        NothingFound(query.trim(), faces.isEmpty(), padding, input::clearText)
    } else {
        CardStack(found, out, padding, slide) { if (card != null) below(card) }
    }
}

/** The search field. It stands on the cloth, right above the keyboard. */
@Composable
fun SearchField(state: TextFieldState) = PrivateKeyboard {
    CountsAsUse(state)
    val ink = MaterialTheme.colorScheme.onPrimary
    val quiet = ink.copy(alpha = 0.78f)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val hint = stringResource(R.string.search_hint)
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(
            Modifier.padding(horizontal = ScreenMargin, vertical = 6.dp).fillMaxWidth()
                .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium).heightIn(min = 52.dp).padding(start = 16.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp))
            BasicTextField(
                state,
                Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
                inputTransformation = InputTransformation.maxLengthTrim(CardLimits.TEXT),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(ink),
                decorator = { input ->
                    Box(Modifier.padding(vertical = 12.dp)) {
                        if (state.text.isEmpty()) Text(hint, color = quiet, style = MaterialTheme.typography.bodyLarge)
                        input()
                    }
                },
            )
            if (state.text.isNotEmpty()) ActionIcon(R.drawable.ic_close, stringResource(R.string.search_clear)) { state.clearText() }
        }
    }
}

@Composable
private fun NothingFound(query: String, noCards: Boolean, padding: PaddingValues, onClear: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(padding.onlyBottom()).verticalScroll(rememberScrollState()).padding(ScreenMargin),
    Arrangement.spacedBy(6.dp),
) {
    Text(
        if (noCards) stringResource(R.string.no_cards) else stringResource(R.string.search_none, query),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleMedium,
    )
    if (!noCards) {
        Text(
            stringResource(R.string.search_none_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
        )
        LinkButton(stringResource(R.string.search_clear), onClick = onClear)
    }
}
