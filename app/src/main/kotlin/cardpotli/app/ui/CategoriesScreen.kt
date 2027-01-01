package cardpotli.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardLimits

private const val CARDS_IN_POCKET = 3

/** How far each card in a pocket looks out above the one before it. */
private val PEEK = 12.dp

/** One pocket for each category, with the cards that are in it, and a last one for making a category. */
@Composable
fun CategoriesScreen(state: AppState.Open, padding: PaddingValues, onOpen: (String) -> Unit, onNew: () -> Unit, onLock: () -> Unit) =
    Column(Modifier.fillMaxSize().padding(padding.withoutBottom())) {
        val cards = state.faces.map { it.card }
        val categories = CardCategories.all(cards, state.categories)
        val count = categories.size
        Header(stringResource(R.string.tab_categories), pluralStringResource(R.plurals.pockets_in_potli, count, count), onLock)
        Column(
            Modifier.weight(1f).fadesAbove(padding).verticalScroll(rememberScrollState()).padding(padding.onlyBottom()).padding(
                horizontal = ScreenMargin,
                vertical = 8.dp,
            ),
        ) {
            val minimum = 132.dp * LocalDensity.current.fontScale
            val tiles = if (state.categories.size < CardLimits.OWN_CATEGORIES) categories + null else categories
            Tiles(tiles, 16.dp, { (it / minimum).toInt().coerceAtMost(if (it >= 560.dp) 4 else 2) }) { category, modifier ->
                if (category == null) {
                    NewPocket(modifier, onNew)
                } else {
                    Pocket(category, cards.filter { it.category == category }, modifier) { onOpen(category) }
                }
            }
        }
    }

/** The outline of a pocket. Its opening hangs a little lower in the middle. */
private fun DrawScope.pocket(inset: Float = 0f) = Path().apply {
    val round = CornerRadius(18.dp.toPx())
    addRoundRect(
        RoundRect(inset, inset, size.width - inset, size.height - inset, bottomLeftCornerRadius = round, bottomRightCornerRadius = round),
    )
    val opening = Path().apply {
        moveTo(0f, 0f)
        quadraticTo(size.width / 2, 16.dp.toPx(), size.width, 0f)
        lineTo(size.width, -1f)
        lineTo(0f, -1f)
        close()
    }
    op(this, opening, PathOperation.Difference)
}

private fun DrawScope.stitches() =
    Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))

@Composable
private fun PressedTile(modifier: Modifier, label: String?, onClick: () -> Unit, content: @Composable () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val press by animateFloatAsState(if (isPressed) 0.96f else 1f, spring(dampingRatio = 0.5f, stiffness = 900f), label = "press")
    Box(
        modifier.graphicsLayer {
            scaleX = press
            scaleY = press
        }.clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (label != null) contentDescription = label },
    ) { content() }
}

@Composable
private fun Pocket(category: String, cards: List<Card>, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val light = if (colours.background.luminance() > 0.5f) 0.4f else 0.06f
    val shades = listOf(lerp(colours.primaryContainer, Color.White, light), colours.primaryContainer)
    val label = category + ", " + pluralStringResource(R.plurals.category_cards, cards.size, cards.size)
    PressedTile(modifier, label, onClick) {
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().heightIn(max = PEEK * 4).clipToBounds()) {
            val shown = cards.take(CARDS_IN_POCKET)
            for (index in shown.indices.reversed()) {
                val fromFront = PEEK * (CARDS_IN_POCKET - 1 - index)
                // The ones further back look smaller.
                CardPicture(
                    shown[index].colour,
                    // Its lower part is in the pocket.
                    Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
                        .padding(start = 3.dp * index, end = 3.dp * index, top = fromFront).fillMaxWidth(),
                )
            }
        }
        Row(
            Modifier.padding(top = PEEK * 3.2f).fillMaxWidth().fillMaxHeight().drawBehind {
                drawPath(pocket(), Brush.verticalGradient(shades))
                val seam = Path().apply {
                    moveTo(8.dp.toPx(), 9.dp.toPx())
                    quadraticTo(size.width / 2, 23.dp.toPx(), size.width - 8.dp.toPx(), 9.dp.toPx())
                }
                drawPath(seam, colours.primary, alpha = 0.55f, style = stitches())
            }.heightIn(min = 84.dp).padding(start = 14.dp, end = 14.dp, top = 32.dp, bottom = 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Text(
                category,
                Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(cards.size.toString(), color = colours.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun NewPocket(modifier: Modifier, onClick: () -> Unit) = PressedTile(modifier, null, onClick) {
    val colour = MaterialTheme.colorScheme.primary
    // The place for a card.
    Canvas(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(PEEK * 3.4f).clipToBounds()) {
        val edge = 1.dp.toPx()
        val top = (PEEK * 1.4f).toPx()
        val radius = CornerRadius(12.dp.toPx())
        drawRoundRect(colour, Offset(edge, top), Size(size.width - 2 * edge, size.height), radius, stitches(), alpha = 0.55f)
    }
    Column(
        Modifier.padding(top = PEEK * 3.2f).fillMaxWidth().fillMaxHeight().drawBehind {
            drawPath(pocket(1.dp.toPx()), colour, style = stitches())
        }.heightIn(min = 84.dp).padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_add), null, Modifier.size(24.dp), colour)
        Text(stringResource(R.string.category_name), color = colour, style = MaterialTheme.typography.labelLarge)
    }
}

/** Makes a category if [old] is null, or changes the cards and name of an existing one. The built-in ones keep their names. */
@Composable
fun EditCategoryScreen(
    model: AppModel,
    state: AppState.Open,
    old: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    onDeleted: () -> Unit,
) {
    val cards = state.faces.map { it.card }
    val categories = CardCategories.all(cards, state.categories)
    val isOwn = old !in CardCategories.BUILT_IN
    val field = remember { TextFieldState(old.orEmpty()) }
    val members = remember { mutableStateListOf<String>().apply { addAll(cards.filter { it.category == old }.map { it.id }) } }
    val focus = remember { FocusRequester() }
    var asksToDelete by remember { mutableStateOf(false) }
    val typed = field.text.trim().toString()
    val existing = categories.firstOrNull { it.equals(typed, ignoreCase = true) && it != old }
    val leave = { if (!model.isBusy) onBack() }
    SwipeBack(onBack = leave)
    LaunchedEffect(Unit) {
        model.clearMessage()
        if (old == null) focus.requestFocus()
    }
    FormPage(
        old ?: stringResource(R.string.category_name),
        leave,
        buttons = {
            WideButton(stringResource(R.string.save), enabled = typed.isNotEmpty() && existing == null && !model.isBusy) {
                val name = if (isOwn) CardCategories.named(typed, categories - listOfNotNull(old).toSet()) else checkNotNull(old)
                model.saveCategory(old, name, members.toSet()) { onSaved(name) }
            }
        },
    ) {
        if (isOwn) {
            PrivateKeyboard {
                TextBox(
                    field,
                    R.string.category_field,
                    R.string.category_hint,
                    KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    Modifier.focusRequester(focus),
                    CardLimits.CATEGORY,
                )
            }
        }
        val problem = existing?.let { stringResource(R.string.category_exists, it) } ?: model.message?.let { stringResource(it) }
        if (problem != null) ProblemText(problem, textAlign = TextAlign.Start)
        if (cards.isNotEmpty()) {
            Column {
                FieldLabel(R.string.category_cards_in_it, Modifier.padding(bottom = 4.dp))
                for (card in cards) {
                    val isIn = card.id in members
                    PickCard(card, isIn, card.category.takeIf { !isIn && it != old && it != CardCategories.OTHER }) {
                        if (isIn) members -= card.id else members += card.id
                    }
                }
            }
        }
        if (isOwn && old != null) {
            TextButton({ asksToDelete = true }, enabled = !model.isBusy) {
                Text(stringResource(R.string.category_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (asksToDelete && old != null) {
        AlertDialog(
            onDismissRequest = { asksToDelete = false },
            title = { Text(stringResource(R.string.category_delete_title, old)) },
            text = { Text(stringResource(R.string.category_delete_text), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton({
                    asksToDelete = false
                    model.deleteCategory(old, onDeleted)
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** @param elsewhere the category that the card would leave */
@Composable
private fun PickCard(card: Card, isIn: Boolean, elsewhere: String?, onToggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(isIn, role = Role.Checkbox) { onToggle() }.heightIn(min = 56.dp).padding(vertical = 6.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    CardPicture(card.colour, Modifier.width(54.dp))
    Column(Modifier.weight(1f)) {
        Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        val now = elsewhere?.let { stringResource(R.string.category_now_in, it) }
        val detail = listOfNotNull(card.subtitle.ifEmpty { null }, now).joinToString(", ")
        if (detail.isNotEmpty()) {
            Text(
                detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    Checkbox(isIn, onCheckedChange = null, Modifier.size(24.dp))
}
