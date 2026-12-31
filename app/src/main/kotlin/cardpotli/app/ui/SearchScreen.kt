package cardpotli.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardLimits
import cardpotli.core.card.CardSearch

@Composable
fun SearchScreen(faces: List<CardFace>, onOpen: (String) -> Unit) = Column {
    val input = remember { TextFieldState() }
    val query = input.text.toString()
    val found = remember(faces, query) {
        val search = CardSearch(query)
        faces.map { it.card }.filter(search::matches)
    }
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(query) { list.scrollToItem(0) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) keyboard?.hide() }

    // On a low screen the keyboard leaves room for the field and little else.
    if (!isLowScreen() || !WindowInsets.isImeVisible) {
        PageTitle(
            stringResource(R.string.tab_search),
            stringResource(R.string.search_subtitle),
            Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = ScreenMargin),
        )
    }
    PrivateKeyboard { SearchField(input) }
    LazyColumn(Modifier.weight(1f), list, PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = ScreenMargin)) {
        if (found.isEmpty()) {
            item { NothingFound(faces.isEmpty()) }
        } else {
            item {
                val text = if (query.isBlank()) R.plurals.search_all else R.plurals.search_found
                Text(
                    pluralStringResource(text, found.size, found.size),
                    Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            items(found, { it.id }) { CardRow(it, Modifier.animateItem().padding(bottom = 8.dp)) { onOpen(it.id) } }
        }
    }
}

@Composable
private fun SearchField(state: TextFieldState) {
    CountsAsUse(state)
    val colours = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val hint = stringResource(R.string.search_hint)
    Row(
        Modifier.padding(horizontal = ScreenMargin, vertical = 12.dp).fillMaxWidth()
            .background(colours.surface, MaterialTheme.shapes.small).border(1.dp, colours.outline, MaterialTheme.shapes.small)
            .heightIn(min = 56.dp).padding(start = 16.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp), colours.onSurfaceVariant)
        BasicTextField(
            state,
            Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
            inputTransformation = InputTransformation.maxLengthTrim(CardLimits.TEXT),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colours.onSurface),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colours.primary),
            decorator = { input ->
                Box(Modifier.padding(vertical = 12.dp)) {
                    if (state.text.isEmpty()) Text(hint, color = colours.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    input()
                }
            },
        )
        if (state.text.isNotEmpty()) {
            Box(Modifier.rotate(45f)) { ActionIcon(R.drawable.ic_add, stringResource(R.string.search_clear)) { state.clearText() } }
        }
    }
}

@Composable
private fun CardRow(card: Card, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(
        onClick,
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colours.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(card.colour.frontBrush, MaterialTheme.shapes.extraSmall), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_wallet), null, Modifier.size(22.dp), Color.White)
            }
            Column(Modifier.weight(1f)) {
                val title = card.title
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(card.nickname.takeIf { it.isNotBlank() && it != title }, card.category).joinToString(" · "),
                    color = colours.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Icon(painterResource(R.drawable.ic_next), null, Modifier.size(20.dp), colours.onSurfaceVariant)
        }
    }
}

@Composable
private fun NothingFound(noCards: Boolean) = Column(
    Modifier.fillMaxWidth().padding(vertical = 32.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    Arrangement.spacedBy(8.dp),
    Alignment.CenterHorizontally,
) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.background(colours.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(14.dp)) {
        Icon(painterResource(if (noCards) R.drawable.ic_wallet else R.drawable.ic_search), null, tint = colours.onSurfaceVariant)
    }
    Text(
        stringResource(if (noCards) R.string.search_empty else R.string.search_none),
        Modifier.padding(top = 8.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        stringResource(if (noCards) R.string.search_empty_hint else R.string.search_none_hint),
        color = colours.onSurfaceVariant,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
    )
}
