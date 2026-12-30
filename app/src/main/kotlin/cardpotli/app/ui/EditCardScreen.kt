package cardpotli.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardColour
import cardpotli.core.card.CardEntry
import cardpotli.core.card.CardExpiry
import cardpotli.core.card.CardKind
import cardpotli.core.card.CardLimits
import cardpotli.core.card.CardNetwork
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import cardpotli.core.card.ExpiryStatus
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class DigitField(@param:StringRes val label: Int, val limit: Int) {
    NUMBER(R.string.number, CardNumber.MAX_LENGTH),
    EXPIRY(R.string.expiry, 4),
    CVV(R.string.cvv, 4),
}

/**
 * What is typed so far. It lives only while the form is open and is never saved by Android.
 * A new card starts with good guesses based on the user's other [cards].
 */
private class CardForm(private val original: Card?, cards: List<Card>) {
    val id = original?.id ?: Card.newId()
    val isNew = original == null

    /** The card that was added last. New cards go to the top, below those kept there. */
    val previous = cards.firstOrNull { !it.pinned } ?: cards.firstOrNull()
    val categories = CardCategories.all(cards)
    private val banks =
        cards.map { it.bank }.filter(String::isNotBlank).groupBy { it }.entries.sortedByDescending { it.value.size }.map { it.key }

    var number by mutableStateOf("")
    var expiry by mutableStateOf("")
    var cvv by mutableStateOf("")
    val holder = TextFieldState()
    val notes = TextFieldState()
    val nickname = TextFieldState(original?.nickname.orEmpty())
    val bank = TextFieldState(original?.bank.orEmpty())
    var kind by mutableStateOf((original ?: previous)?.kind ?: CardKind.CREDIT)
    var colour by mutableStateOf(original?.colour ?: CardColour.entries.minBy { colour -> cards.count { it.colour == colour } })
    var chosenNetwork by mutableStateOf<CardNetwork?>(null)
    var chosenCategory by mutableStateOf(original?.category)

    /** True while the user names a category of their own in [newCategory]. */
    var isNewCategory by mutableStateOf(false)
    val newCategory = TextFieldState()

    val network get() = chosenNetwork ?: CardNetwork.detect(number)
    val category get() = chosenCategory ?: CardCategories.mentioned(nickname.value, categories) ?: CardCategories.BUILT_IN.first()
    val expiryText get() = if (expiry.length > 2) expiry.take(2) + "/" + expiry.drop(2) else expiry
    val parsedExpiry get() = CardExpiry.parseOrNull(expiryText)
    val status get() = parsedExpiry?.let { CardExpiry.status(it, LocalDate.now()) } ?: ExpiryStatus.VALID
    val looksWrong get() = number.length >= network.lengths.min() && !CardNumber.passesLuhn(number)
    val suggestedBanks get() = banks.filter { it.startsWith(bank.value, ignoreCase = true) && it != bank.value }

    private fun typed() = listOf(holder, notes, nickname, bank, newCategory).map { it.value } +
        listOf(number, expiry, cvv, kind, colour, chosenNetwork, chosenCategory, isNewCategory)

    private var untouched by mutableStateOf(typed())
    val isChanged get() = typed() != untouched

    fun fill(secrets: CardSecrets) {
        number = secrets.number
        expiry = secrets.expiry?.let(CardExpiry::format)?.filter(Char::isDigit).orEmpty()
        cvv = secrets.cvv.orEmpty()
        holder.setTextAndPlaceCursorAtEnd(secrets.holder)
        notes.setTextAndPlaceCursorAtEnd(secrets.notes)
        // Keep a network that the user corrected earlier.
        chosenNetwork = original?.network?.takeIf { it != CardNetwork.detect(number) }
        untouched = typed()
    }

    /** Most cards of one person carry the same name. */
    fun fillHolder(name: String) {
        holder.setTextAndPlaceCursorAtEnd(name)
        untouched = typed()
    }

    fun value(field: DigitField) = when (field) {
        DigitField.NUMBER -> number
        DigitField.EXPIRY -> expiry
        DigitField.CVV -> cvv
    }

    fun set(field: DigitField, value: String) = when (field) {
        DigitField.NUMBER -> number = value
        DigitField.EXPIRY -> expiry = value
        DigitField.CVV -> cvv = value
    }

    /** Adds a digit and returns true when the field is complete, so that the next one can follow. */
    fun type(field: DigitField, digit: Char): Boolean {
        val old = value(field)
        if (old.length == field.limit) return false
        // No month starts with 2 to 9, so 8 can only mean 08.
        set(field, if (field == DigitField.EXPIRY && old.isEmpty() && digit > '1') "0$digit" else old + digit)
        return when (field) {
            DigitField.NUMBER -> number.length == (if (16 in network.lengths) 16 else network.lengths.max()) &&
                CardNumber.passesLuhn(number)

            DigitField.EXPIRY -> parsedExpiry != null

            DigitField.CVV -> false
        }
    }

    /** A problem that must be fixed before saving, or null. */
    fun problem(field: DigitField): Int? = when (field) {
        DigitField.NUMBER -> if (number.length < CardNumber.MIN_LENGTH) R.string.number_short else null
        DigitField.EXPIRY -> if (expiry.isNotEmpty() && parsedExpiry == null) R.string.expiry_wrong else null
        DigitField.CVV -> if (cvv.length in 1..2) R.string.cvv_wrong else null
    }

    fun card() = Card(
        id,
        nickname.value,
        bank.value,
        network,
        kind,
        colour,
        CardNumber.lastFour(number),
        original?.pinned ?: false,
        if (isNewCategory) CardCategories.named(newCategory.value, categories) else category,
    )

    fun entry() = CardEntry(card(), CardSecrets(number, parsedExpiry, cvv.ifEmpty { null }, holder.value, notes.value))
}

private val TextFieldState.value get() = text.trim().toString()

@Composable
fun EditCardScreen(model: AppModel, state: AppState.Open, card: Card?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    /** The card saved just before this one, when several are added in a row. */
    var justSaved by remember { mutableStateOf<Card?>(null) }
    key(justSaved?.id) {
        val form = remember { CardForm(card, state.faces.map { it.card }) }
        var isReady by remember { mutableStateOf(form.isNew) }
        val scope = rememberCoroutineScope()
        val gate = rememberSecretsGate(model, state)

        fun load() = gate {
            scope.launch {
                model.secrets(form.id)?.let {
                    form.fill(it)
                    isReady = true
                }
            }
        }
        LaunchedEffect(Unit) {
            model.clearMessage()
            if (form.isNew) form.previous?.let { model.secrets(it.id) }?.let { form.fillHolder(it.holder) } else load()
        }
        if (isReady) {
            PrivateKeyboard { Form(model, state, form, gate, justSaved, onBack, onSaved, onNext = { justSaved = it }) }
        } else {
            Page {
                TopBar(stringResource(R.string.edit_card), onBack)
                if (state.secretsLocked) {
                    Column(Modifier.padding(ScreenMargin), Arrangement.spacedBy(20.dp)) {
                        Text(stringResource(R.string.form_locked), style = MaterialTheme.typography.bodyLarge)
                        WideButton(stringResource(R.string.form_ask_password), onClick = ::load)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Form(
    model: AppModel,
    state: AppState.Open,
    form: CardForm,
    gate: (action: () -> Unit) -> Unit,
    justSaved: Card?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    onNext: (Card) -> Unit,
) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val isLow = isLowScreen()
    var active by remember { mutableStateOf(if (form.isNew) DigitField.NUMBER else null) }
    var tries by remember { mutableIntStateOf(0) }
    var duplicateOf by remember { mutableStateOf<Card?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val places = remember { DigitField.entries.associateWith { BringIntoViewRequester() } }
    val holderFocus = remember { FocusRequester() }
    val bankFocus = remember { FocusRequester() }
    val nicknameFocus = remember { FocusRequester() }

    LaunchedEffect(active, tries) {
        withFrameNanos {} // The keypad takes its room first.
        active?.let { places.getValue(it).bringIntoView() }
    }
    LaunchedEffect(form.number, state.secretsLocked) {
        duplicateOf = if (form.problem(DigitField.NUMBER) == null) model.findByNumber(form.number, form.id) else null
    }

    fun leave() = if (form.isChanged) askDiscard = true else onBack()
    BackHandler(enabled = form.isChanged, onBack = ::leave)

    fun select(field: DigitField) {
        focus.clearFocus()
        active = field
    }

    fun next(field: DigitField) {
        val following = DigitField.entries.getOrNull(field.ordinal + 1)
        active = following
        if (following == null && form.isNew) {
            if (form.holder.text.isEmpty()) {
                holderFocus.requestFocus()
            } else if (form.bank.text.isEmpty()) {
                bankFocus.requestFocus()
            }
        }
    }

    fun save(addAnother: Boolean) {
        tries++
        focus.clearFocus()
        active = DigitField.entries.firstOrNull { form.problem(it) != null }
        if (active != null) return
        val alreadyWarned = duplicateOf != null
        gate {
            scope.launch {
                if (!alreadyWarned) duplicateOf = model.findByNumber(form.number, form.id)
                if (alreadyWarned || duplicateOf == null) {
                    val entry = form.entry()
                    model.save(entry) { if (addAnother) onNext(entry.card) else onSaved(entry.card.id) }
                } else {
                    places.getValue(DigitField.NUMBER).bringIntoView()
                }
            }
        }
    }

    KeypadPage({
        TopBar(stringResource(if (form.isNew) R.string.add_card else R.string.edit_card), onBack = ::leave) {
            if (isLow) {
                Button({ save(false) }, enabled = !model.isBusy) {
                    Text(stringResource(if (duplicateOf != null) R.string.save_anyway else R.string.save))
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val hasRoom = !isLow && maxHeight >= 400.dp
            Column {
                AnimatedVisibility(hasRoom) { Preview(form, Modifier.padding(top = 4.dp, bottom = 12.dp)) }
                CompositionLocalProvider(LocalBringIntoViewSpec provides RoomBelow) {
                    Column(
                        Modifier.weight(1f).softEdges(scroll).verticalScroll(scroll).padding(horizontal = ScreenMargin, vertical = 4.dp)
                            .semantics { isSensitiveData = true },
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (form.isNew) FormNote(justSaved.takeIf { form.number.isEmpty() })
                        DigitFields(form, active, hasTried = tries > 0, duplicateOf, places, onSelect = ::select)
                        val textField = Modifier.onFocusChanged { if (it.isFocused) active = null }
                        TextBox(form.holder, R.string.holder, R.string.optional, words(), textField.focusRequester(holderFocus))
                        Column {
                            TextBox(form.bank, R.string.bank, R.string.bank_hint, words(), textField.focusRequester(bankFocus))
                            BankSuggestions(form.suggestedBanks) {
                                form.bank.setTextAndPlaceCursorAtEnd(it)
                                if (form.nickname.text.isEmpty()) nicknameFocus.requestFocus()
                            }
                        }
                        TextBox(
                            form.nickname,
                            R.string.nickname,
                            R.string.nickname_hint,
                            words(ImeAction.Done),
                            textField.focusRequester(nicknameFocus),
                        )
                        CategoryPicker(form) { active = null }
                        ColourPicker(form.colour) { form.colour = it }
                        FieldLabel(R.string.card_type, Modifier.padding(top = 6.dp))
                        Segments(CardKind.entries, form.kind, { form.kind = it }) {
                            stringResource(if (it == CardKind.CREDIT) R.string.credit else R.string.debit)
                        }
                        TextBox(
                            form.notes,
                            R.string.notes,
                            R.string.notes_hint,
                            KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
                            textField,
                            CardLimits.NOTES,
                        )
                    }
                }
            }
        }
        model.message?.let { ProblemText(stringResource(it), Modifier.fillMaxWidth().padding(horizontal = ScreenMargin, vertical = 8.dp)) }
    }) {
        if (!isLow) {
            SaveBar(
                canAddAnother = form.isNew && duplicateOf == null,
                isDuplicate = duplicateOf != null,
                enabled = !model.isBusy,
                onSave = ::save,
            )
        }
        val field = active
        if (field != null) {
            val label = stringResource(field.label)
            DigitKeypad(
                onDigit = { if (form.type(field, it)) next(field) },
                onDelete = { form.set(field, form.value(field).dropLast(1)) },
                onOk = { next(field) },
                // Screen readers announce a new pane title, so moving on to the next field is heard.
                modifier = Modifier.padding(horizontal = 32.dp).padding(bottom = 8.dp).semantics { paneTitle = label },
            )
        } else if (isLow && !WindowInsets.isImeVisible) {
            Preview(form)
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            confirmButton = { TextButton(onBack) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton({ askDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_text)) },
        )
    }
}

/** The number, expiry and CVV, which are typed on our own keypad. */
@Composable
private fun DigitFields(
    form: CardForm,
    active: DigitField?,
    hasTried: Boolean,
    duplicateOf: Card?,
    places: Map<DigitField, BringIntoViewRequester>,
    onSelect: (DigitField) -> Unit,
) {
    @Composable
    fun Field(field: DigitField, @StringRes hint: Int, problem: String?, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) =
        Box(modifier.bringIntoViewRequester(places.getValue(field))) {
            val text = when (field) {
                DigitField.NUMBER -> CardNumber.grouped(form.number)
                DigitField.EXPIRY -> form.expiryText
                DigitField.CVV -> form.cvv
            }
            DigitBox(field.label, text, hint, problem, field == active, { onSelect(field) }, end)
        }

    val numberProblem = when {
        hasTried && form.problem(DigitField.NUMBER) != null -> stringResource(R.string.number_short)
        duplicateOf != null -> stringResource(R.string.number_duplicate, duplicateOf.title)
        form.looksWrong -> stringResource(R.string.number_suspicious)
        else -> null
    }
    Field(DigitField.NUMBER, R.string.number_hint, numberProblem) { if (form.number.isNotEmpty()) NetworkPicker(form) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val expiryProblem = form.problem(DigitField.EXPIRY)?.takeIf { hasTried || form.expiry.length == 4 }
        Field(DigitField.EXPIRY, R.string.expiry_hint, expiryProblem?.let { stringResource(it) }, Modifier.weight(1f))
        val cvvProblem = form.problem(DigitField.CVV)?.takeIf { hasTried }
        Field(DigitField.CVV, R.string.cvv_hint, cvvProblem?.let { stringResource(it) }, Modifier.weight(1f))
    }
    if (active == DigitField.CVV || form.cvv.isNotEmpty()) {
        Text(
            stringResource(R.string.cvv_warning),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun words(action: ImeAction = ImeAction.Next) =
    KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = action)

/** Shows some room below the field in use, for its suggestions and to hint at what follows. */
@OptIn(ExperimentalFoundationApi::class)
private object RoomBelow : BringIntoViewSpec {
    private const val PIXELS = 200

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
        super.calculateScrollDistance(offset, size + PIXELS, containerSize)
}

/** Lets the form fade out where more of it can be scrolled into view. */
@Composable
private fun Modifier.softEdges(scroll: ScrollState): Modifier {
    val page = MaterialTheme.colorScheme.background
    return drawWithContent {
        drawContent()
        val height = 20.dp.toPx()
        if (scroll.canScrollBackward) drawRect(Brush.verticalGradient(listOf(page, Color.Transparent), 0f, height))
        if (scroll.canScrollForward) {
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, page), size.height - height, size.height))
        }
    }
}

/** The card as it will look in the wallet, only smaller. */
@Composable
private fun Preview(form: CardForm, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth(), Alignment.Center) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * 0.7f, density.fontScale)) {
        CardFront(form.card(), Modifier.width(340.dp).clearAndSetSemantics {}, form.status)
    }
}

/** What people need to know before they type: the form is lost when the app locks, or the last card is safe. */
@Composable
private fun FormNote(justSaved: Card?) = Text(
    if (justSaved != null) stringResource(R.string.form_saved, justSaved.title) else stringResource(R.string.form_clears),
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    color = if (justSaved != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun SaveBar(canAddAnother: Boolean, isDuplicate: Boolean, enabled: Boolean, onSave: (addAnother: Boolean) -> Unit) = Row(
    Modifier.padding(horizontal = ScreenMargin, vertical = 10.dp).height(IntrinsicSize.Max),
    Arrangement.spacedBy(12.dp),
) {
    val button = Modifier.weight(1f).fillMaxHeight()
    if (canAddAnother) {
        FilledTonalButton({ onSave(true) }, button.heightIn(min = 56.dp), enabled, MaterialTheme.shapes.small) {
            Text(stringResource(R.string.save_next), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
        }
    }
    WideButton(stringResource(if (isDuplicate) R.string.save_anyway else R.string.save), button, enabled) { onSave(false) }
}

/** The detected network. Tapping it lets the user correct a wrong guess. */
@Composable
private fun NetworkPicker(form: CardForm) = Box {
    var isOpen by remember { mutableStateOf(false) }
    val name = if (form.network == CardNetwork.UNKNOWN) stringResource(R.string.network) else form.network.displayName
    val label = stringResource(R.string.network_choose, name)
    TextButton({ isOpen = true }, Modifier.semantics { contentDescription = label }) {
        Text(name, textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
        Icon(painterResource(R.drawable.ic_next), null, Modifier.padding(start = 4.dp).size(16.dp).rotate(90f))
    }
    DropdownMenu(isOpen, { isOpen = false }, shape = MaterialTheme.shapes.medium) {
        for (network in CardNetwork.entries) {
            DropdownMenuItem(
                { Text(network.displayName, style = MaterialTheme.typography.bodyLarge) },
                onClick = {
                    form.chosenNetwork = network.takeIf { it != CardNetwork.detect(form.number) }
                    isOpen = false
                },
                trailingIcon = { if (network == form.network) Icon(painterResource(R.drawable.ic_check), null) },
            )
        }
    }
}

@Composable
private fun BankSuggestions(banks: List<String>, onSelect: (String) -> Unit) {
    if (banks.isEmpty()) return
    Row(Modifier.padding(top = 2.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (bank in banks) {
            SuggestionChip(
                { onSelect(bank) },
                { Text(bank, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

@Composable
private fun CategoryPicker(form: CardForm, onFocus: () -> Unit) = Column(Modifier.padding(top = 6.dp).selectableGroup()) {
    FieldLabel(R.string.category)
    val newFocus = remember { FocusRequester() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (category in form.categories) {
            PickChip(category, !form.isNewCategory && category == form.category) {
                form.isNewCategory = false
                form.chosenCategory = category
            }
        }
        PickChip(stringResource(R.string.category_new), form.isNewCategory) { form.isNewCategory = true }
    }
    if (!form.isNewCategory) return@Column
    TextBox(
        form.newCategory,
        R.string.category_name,
        R.string.category_hint,
        KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        Modifier.padding(top = 4.dp).focusRequester(newFocus).onFocusChanged { if (it.isFocused) onFocus() },
        CardLimits.CATEGORY,
    )
    LaunchedEffect(Unit) { newFocus.requestFocus() }
}

@Composable
private fun PickChip(name: String, isSelected: Boolean, onClick: () -> Unit) = FilterChip(
    isSelected,
    onClick,
    { Text(name) },
    leadingIcon = if (isSelected) ({ Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }) else null,
)

@Composable
private fun ColourPicker(selected: CardColour, onSelect: (CardColour) -> Unit) =
    Column(Modifier.padding(top = 6.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
        val names = stringArrayResource(R.array.colours)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(R.string.colour)
            Text(names[selected.ordinal], style = MaterialTheme.typography.labelLarge)
        }
        Tiles(CardColour.entries, 6.dp, { if (it >= 560.dp) 10 else 5 }) { colour, modifier ->
            val ring = if (colour == selected) MaterialTheme.colorScheme.primary else Color.Transparent
            Box(
                modifier.border(2.dp, ring, MaterialTheme.shapes.small)
                    .selectable(colour == selected, role = Role.RadioButton) { onSelect(colour) }
                    .semantics { contentDescription = names[colour.ordinal] }
                    .padding(4.dp).height(44.dp).clip(MaterialTheme.shapes.extraSmall).background(colour.frontBrush),
                Alignment.Center,
            ) {
                if (colour == selected) Icon(painterResource(R.drawable.ic_check), null, tint = Color.White)
            }
        }
    }
