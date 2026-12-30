package cardpotli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.CardFace
import cardpotli.app.ClipboardCleaner
import cardpotli.app.R
import cardpotli.core.card.CardNumber
import cardpotli.core.card.CardSecrets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HIDE_AFTER_MS = 30_000L

@Composable
fun CardDetailScreen(model: AppModel, face: CardFace, onBack: () -> Unit, onEdit: () -> Unit) = Page {
    var confirmDelete by remember { mutableStateOf(false) }
    val card = face.card
    TopBar("", onBack) {
        TextButton(onEdit) { Text(stringResource(R.string.edit)) }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        CardFaceView(face, Modifier.padding(horizontal = ScreenMargin))
        CardSecretsPanel(model, face)
        ProblemText(model.message?.let { stringResource(it) }, Modifier.fillMaxWidth())
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ model.setPinned(card.id, !card.pinned) }, enabled = !model.isBusy) {
                Text(stringResource(if (card.pinned) R.string.unpin else R.string.pin_top))
            }
            TextButton({ confirmDelete = true }, enabled = !model.isBusy) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_text, card.title)) },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    model.delete(card.id, onDeleted = onBack)
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The full number and other secrets. They are decrypted on "Show" and forgotten after 30 seconds. */
@Composable
fun CardSecretsPanel(model: AppModel, face: CardFace) {
    var secrets by remember { mutableStateOf<CardSecrets?>(null) }
    var copied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shown = secrets
    LaunchedEffect(shown) {
        if (shown != null) {
            delay(HIDE_AFTER_MS)
            secrets = null
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(5_000)
            copied = false
        }
    }
    Column(Modifier.padding(horizontal = ScreenMargin), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
                .padding(16.dp).semantics { isSensitiveData = true },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Detail(
                R.string.number,
                shown?.let { CardNumber.grouped(it.number) } ?: stringResource(R.string.ending_long, face.card.lastFour),
                MaterialTheme.typography.headlineSmall,
                speakDigits = true,
            )
            if (shown != null) {
                shown.cvv?.let { Detail(R.string.cvv, it, MaterialTheme.typography.headlineSmall, speakDigits = true) }
                if (shown.holder.isNotBlank()) Detail(R.string.holder, shown.holder)
                if (shown.notes.isNotBlank()) Detail(R.string.notes, shown.notes)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val button = Modifier.weight(1f).heightIn(min = 52.dp)
            val shape = MaterialTheme.shapes.small
            Button({
                if (shown !=
                    null
                ) {
                    secrets = null
                } else {
                    scope.launch { secrets = model.secrets(face.card.id) }
                }
            }, button, shape = shape) {
                Text(stringResource(if (shown != null) R.string.hide else R.string.show))
            }
            val label = stringResource(R.string.number)
            OutlinedButton({
                scope.launch {
                    val number = (shown ?: model.secrets(face.card.id))?.number ?: return@launch
                    ClipboardCleaner.copy(context, label, number)
                    copied = true
                }
            }, button, shape = shape) { Text(stringResource(R.string.copy_number)) }
        }
        val hint = if (copied) {
            R.string.copied
        } else if (shown != null) {
            R.string.hides_soon
        } else {
            null
        }
        Text(
            hint?.let { stringResource(it) }.orEmpty(),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun Detail(label: Int, value: String, style: TextStyle = MaterialTheme.typography.bodyLarge, speakDigits: Boolean = false) {
    val name = stringResource(label)
    Column(
        Modifier.semantics(mergeDescendants = true) {
            if (speakDigits) contentDescription = "$name, ${value.filter(Char::isDigit).toList().joinToString(" ")}"
        },
    ) {
        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, style = style)
    }
}
