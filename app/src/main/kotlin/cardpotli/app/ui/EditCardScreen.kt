package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import kotlinx.coroutines.launch

private enum class DigitField(val limit: Int) { NUMBER(CardNumber.MAX_LENGTH), EXPIRY(4), CVV(4) }

/** What is typed so far. It lives only while the form is open and is never saved by Android. */
private class CardForm(private val original: Card?) {
    val id = original?.id ?: Card.newId()
    var number by mutableStateOf("")
    var expiry by mutableStateOf("")
    var cvv by mutableStateOf("")
    var holder by mutableStateOf("")
    var notes by mutableStateOf("")
    var nickname by mutableStateOf(original?.nickname.orEmpty())
    var bank by mutableStateOf(original?.bank.orEmpty())
    var kind by mutableStateOf(original?.kind ?: CardKind.CREDIT)
    var colour by mutableStateOf(original?.colour ?: CardColour.entries.random())
    var category by mutableStateOf(original?.category ?: CardCategories.BUILT_IN.first())
    var chosenNetwork by mutableStateOf<CardNetwork?>(null)

    val network get() = chosenNetwork ?: CardNetwork.detect(number)
    val expiryText get() = if (expiry.length > 2) expiry.take(2) + "/" + expiry.drop(2) else expiry
    val parsedExpiry get() = CardExpiry.parseOrNull(expiryText)
    val looksWrong get() = number.length >= network.lengths.min() && !CardNumber.passesLuhn(number)

    fun fill(secrets: CardSecrets) {
        number = secrets.number
        expiry = secrets.expiry?.let(CardExpiry::format)?.filter(Char::isDigit).orEmpty()
        cvv = secrets.cvv.orEmpty()
        holder = secrets.holder
        notes = secrets.notes
        // Keep a network that the user corrected earlier.
        chosenNetwork = original?.network?.takeIf { it != CardNetwork.detect(number) }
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

    /** A problem that must be fixed before saving, or null. */
    fun problem(field: DigitField): Int? = when (field) {
        DigitField.NUMBER -> if (number.length < CardNumber.MIN_LENGTH) R.string.number_short else null
        DigitField.EXPIRY -> if (expiry.isNotEmpty() && parsedExpiry == null) R.string.expiry_wrong else null
        DigitField.CVV -> if (cvv.length in 1..2) R.string.cvv_wrong else null
    }

    fun card() = Card(
        id,
        nickname.trim(),
        bank.trim(),
        network,
        kind,
        colour,
        CardNumber.lastFour(number),
        original?.pinned ?: false,
        category,
    )

    fun entry() = CardEntry(card(), CardSecrets(number, parsedExpiry, cvv.ifEmpty { null }, holder.trim(), notes.trim()))
}

@Composable
fun EditCardScreen(model: AppModel, state: AppState.Open, card: Card?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val form = remember { CardForm(card) }
    var ready by remember { mutableStateOf(card == null) }
    LaunchedEffect(Unit) {
        if (card != null) {
            model.secrets(card.id)?.let {
                form.fill(it)
                ready = true
            }
        }
    }
    if (ready) PrivateKeyboard { Form(model, form, isNew = card == null, onBack, onSaved) }
}

@Composable
private fun Form(model: AppModel, form: CardForm, isNew: Boolean, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(if (isNew) DigitField.NUMBER else null) }
    var tried by remember { mutableStateOf(false) }
    var duplicateOf by remember { mutableStateOf<Card?>(null) }

    fun save() {
        tried = true
        active = DigitField.entries.firstOrNull { form.problem(it) != null }
        focus.clearFocus()
        if (active != null) return
        scope.launch {
            val duplicate = if (duplicateOf == null) model.findByNumber(form.number, form.id) else null
            if (duplicate != null) duplicateOf = duplicate else model.save(form.entry()) { onSaved(form.id) }
        }
    }

    KeypadPage({
        TopBar(stringResource(if (isNew) R.string.add_card else R.string.edit_card), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin, vertical = 8.dp)
                .semantics { isSensitiveData = true },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CardFront(form.card(), Modifier.padding(horizontal = 40.dp))
            val numberProblem = when {
                tried && form.problem(DigitField.NUMBER) != null -> stringResource(R.string.number_short)
                duplicateOf != null -> stringResource(R.string.number_duplicate, duplicateOf!!.title)
                form.looksWrong -> stringResource(R.string.number_suspicious)
                else -> null
            }
            Row {
                DigitBox(
                    R.string.number,
                    CardNumber.grouped(form.number),
                    R.string.number_hint,
                    numberProblem,
                    isActive = active == DigitField.NUMBER,
                ) {
                    focus.clearFocus()
                    active = DigitField.NUMBER
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val expiryProblem = form.problem(DigitField.EXPIRY)?.takeIf { tried || form.expiry.length == 4 }
                DigitBox(
                    R.string.expiry,
                    form.expiryText,
                    R.string.expiry_hint,
                    expiryProblem?.let { stringResource(it) },
                    active == DigitField.EXPIRY,
                ) {
                    focus.clearFocus()
                    active = DigitField.EXPIRY
                }
                val cvvProblem = form.problem(DigitField.CVV)?.takeIf { tried }
                DigitBox(R.string.cvv, form.cvv, R.string.cvv_hint, cvvProblem?.let { stringResource(it) }, active == DigitField.CVV) {
                    focus.clearFocus()
                    active = DigitField.CVV
                }
            }
            if (active == DigitField.CVV || form.cvv.isNotEmpty()) {
                Text(
                    stringResource(R.string.cvv_warning),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val onFocus = { active = null }
            TextBox(R.string.nickname, form.nickname, R.string.nickname_hint, onFocus) { form.nickname = it }
            TextBox(R.string.bank, form.bank, R.string.optional, onFocus) { form.bank = it }
            TextBox(R.string.holder, form.holder, R.string.optional, onFocus) { form.holder = it }
            TextBox(R.string.notes, form.notes, R.string.notes_hint, onFocus, CardLimits.NOTES) { form.notes = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(form.kind == CardKind.CREDIT, { form.kind = CardKind.CREDIT }, { Text(stringResource(R.string.credit)) })
                FilterChip(form.kind == CardKind.DEBIT, { form.kind = CardKind.DEBIT }, { Text(stringResource(R.string.debit)) })
            }
            SectionLabel(R.string.network)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (network in CardNetwork.entries) {
                    FilterChip(form.network == network, { form.chosenNetwork = network }, { Text(network.displayName) })
                }
            }
            SectionLabel(R.string.colour)
            ColourRow(form.colour) { form.colour = it }
            ProblemText(model.message?.let { stringResource(it) }, Modifier.fillMaxWidth())
        }
    }) {
        when (val field = active) {
            null -> WideButton(
                stringResource(if (duplicateOf != null) R.string.save_anyway else R.string.save),
                Modifier.padding(horizontal = ScreenMargin, vertical = 12.dp),
                enabled = !model.isBusy,
                onClick = ::save,
            )

            else -> DigitKeypad(
                onDigit = {
                    val value = form.value(field) + it
                    if (value.length <= field.limit) form.set(field, value)
                    if (field == DigitField.NUMBER) duplicateOf = null
                },
                onDelete = {
                    form.set(field, form.value(field).dropLast(1))
                    if (field == DigitField.NUMBER) duplicateOf = null
                },
                onOk = { active = DigitField.entries.getOrNull(field.ordinal + 1) },
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: Int) =
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)

/** Looks like a text field, but takes its digits from our own keypad. */
@Composable
private fun RowScope.DigitBox(label: Int, value: String, hint: Int, problem: String?, isActive: Boolean, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val outline = if (problem != null) {
        colours.error
    } else if (isActive) {
        colours.primary
    } else {
        colours.outline
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                .border(if (isActive) 2.dp else 1.dp, outline, MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) {},
        ) {
            Text(
                stringResource(label),
                color = if (isActive) colours.primary else colours.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                value.ifEmpty { stringResource(hint) },
                color = if (value.isEmpty()) colours.onSurfaceVariant else colours.onSurface,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (problem != null) Text(problem, color = colours.error, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TextBox(label: Int, value: String, hint: Int, onFocus: () -> Unit, limit: Int = CardLimits.TEXT, onChange: (String) -> Unit) =
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(limit)) },
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        label = { Text(stringResource(label)) },
        placeholder = { Text(stringResource(hint)) },
        singleLine = limit == CardLimits.TEXT,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false),
    )

@Composable
private fun ColourRow(selected: CardColour, onSelect: (CardColour) -> Unit) {
    val names = stringArrayResource(R.array.colours)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (colour in CardColour.entries) {
            Box(
                Modifier.selectable(colour == selected, role = Role.RadioButton) { onSelect(colour) }
                    .semantics { contentDescription = names[colour.ordinal] }
                    .padding(6.dp).size(40.dp).background(colour.frontBrush, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (colour == selected) Icon(painterResource(R.drawable.ic_check), null, tint = Color.White)
            }
        }
    }
}
