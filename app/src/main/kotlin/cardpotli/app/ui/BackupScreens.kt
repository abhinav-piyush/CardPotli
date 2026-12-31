package cardpotli.app.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.FilePicker
import cardpotli.app.LockProblem
import cardpotli.app.R
import cardpotli.app.Restore
import cardpotli.core.backup.ParsedCode
import cardpotli.core.backup.RecoveryCode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The Backup group in Settings. */
@Composable
fun BackupSettings(model: AppModel, onOpen: (SettingPage) -> Unit) = SettingsGroup(stringResource(R.string.backup_group)) {
    SettingRow(stringResource(R.string.backup_create), lastBackup(model), onClick = { onOpen(SettingPage.BACKUP) })
    SettingRow(stringResource(R.string.backup_restore), onClick = { onOpen(SettingPage.RESTORE) })
}

@Composable
private fun lastBackup(model: AppModel): String {
    val date = model.lastBackup ?: return stringResource(R.string.backup_none)
    return stringResource(if (model.changedSinceBackup) R.string.backup_last_changed else R.string.backup_last, date.display())
}

private fun LocalDate.display() = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))

@Composable
fun BackupScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    val gate = rememberSecretsGate(model, state)
    val hasCards = state.faces.isNotEmpty()
    BackHandler { if (!model.isBusy) onBack() }
    BackupPage(
        title = R.string.backup_create,
        onBack = { if (!model.isBusy) onBack() },
        button = stringResource(if (model.isBusy) R.string.backup_encrypting else R.string.backup_choose_place),
        enabled = hasCards && !model.isBusy && !model.isSavingBackup,
        onButton = { gate(model::makeBackup) },
    ) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(vertical = 6.dp)) {
                Point(R.string.backup_what, R.string.backup_what_text)
                Point(R.string.backup_where, R.string.backup_where_text)
                Point(R.string.backup_code, R.string.backup_code_text)
            }
        }
        MutedText(stringResource(if (hasCards) R.string.backup_locks else R.string.backup_no_cards))
        ProblemText(model.message?.let { stringResource(it) })
    }
}

/**
 * Restores into the open vault, on a new phone, or over saved cards that are damaged. Leaving it
 * always drops the picked file.
 */
@Composable
fun RestoreScreen(model: AppModel, onBack: () -> Unit) {
    val leave = {
        if (!model.isBusy) {
            model.endRestore()
            onBack()
        }
    }
    BackHandler(onBack = leave)
    val state = model.state
    when (val step = model.restore) {
        null -> ChooseFile(model, leave)

        Restore.Reading -> Working(R.string.restore_reading, leave)

        is Restore.NeedsCode ->
            if (state is AppState.Open && !step.ownCodeTried) OwnCode(model, state, leave) else BackupCode(model, step, leave)

        is Restore.Found ->
            if (state is AppState.Open) {
                FoundCards(model, step, leave)
            } else {
                val hint = pluralStringResource(R.plurals.restore_pin, step.cards, step.cards)
                ChoosePin(model, stringResource(R.string.pin_choose), hint, model::restoreVault)
            }

        is Restore.Done -> Restored(step, leave)
    }
}

@Composable
private fun ChooseFile(model: AppModel, onBack: () -> Unit) =
    BackupPage(R.string.backup_restore, onBack, stringResource(R.string.restore_choose_file), onButton = model::pickBackup) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(vertical = 6.dp)) {
                Point(R.string.restore_need, R.string.restore_need_text)
                if (model.state is AppState.Open) Point(R.string.restore_keeps, R.string.restore_keeps_text)
                if (model.state is AppState.Locked) Point(R.string.restore_damaged_kept, R.string.restore_damaged_kept_text)
            }
        }
    }

@Composable
private fun Working(@StringRes text: Int, onBack: () -> Unit) = Page {
    TopBar(stringResource(R.string.backup_restore), onBack)
    Text(
        stringResource(text),
        Modifier.padding(ScreenMargin).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** This vault's own code opens most backups, so nobody has to type it. It is a secret, so the second password comes first. */
@Composable
private fun OwnCode(model: AppModel, state: AppState.Open, onBack: () -> Unit) {
    val gate = rememberSecretsGate(model, state)
    if (!state.secretsLocked) {
        LaunchedEffect(model.restore) { model.openBackup() }
        Working(R.string.restore_opening, onBack)
    } else {
        BackupPage(R.string.restore_ready, onBack, stringResource(R.string.restore_continue), onButton = { gate { model.openBackup() } }) {
            Text(stringResource(R.string.restore_ready_text), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun BackupCode(model: AppModel, step: Restore.NeedsCode, onBack: () -> Unit) {
    var typo by remember(step) { mutableStateOf(false) }
    val canType = !model.isBusy

    fun type(text: String) {
        typo = false
        step.isWrong = false
        step.typed = text
    }
    KeypadPage({
        TopBar("", onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.restore_code),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                stringResource(if (step.ownCodeTried) R.string.restore_code_other else R.string.code_enter_hint),
                style = MaterialTheme.typography.bodyLarge,
            )
            CodeGroups(step.typed.padEnd(CODE_LENGTH, '·').chunked(4))
            ProblemText(
                when {
                    typo -> stringResource(R.string.code_typo)
                    step.isWrong -> stringResource(R.string.restore_code_wrong)
                    else -> model.message?.let { stringResource(it) }
                },
            )
        }
    }) {
        CodeKeypad(
            onCharacter = { if (canType && step.typed.length < CODE_LENGTH) type(step.typed + it) },
            onDelete = { if (canType) type(step.typed.dropLast(1)) },
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        WideButton(
            stringResource(if (model.isBusy) R.string.restore_opening else R.string.code_open),
            Modifier.padding(ScreenMargin),
            enabled = canType && step.typed.length == CODE_LENGTH,
        ) {
            when (val parsed = RecoveryCode.parse(step.typed)) {
                is ParsedCode.Valid -> model.openBackup(parsed.code)
                is ParsedCode.Invalid -> typo = true
            }
        }
    }
}

@Composable
private fun FoundCards(model: AppModel, found: Restore.Found, onBack: () -> Unit) {
    val canAdd = found.new > 0 && found.hasRoom
    BackupPage(
        title = R.string.restore_found,
        onBack = onBack,
        button = when {
            model.isBusy -> stringResource(R.string.restore_adding)
            canAdd -> pluralStringResource(R.plurals.restore_add, found.new, found.new)
            else -> stringResource(R.string.restore_done)
        },
        enabled = !model.isBusy,
        onButton = if (canAdd) model::addFromBackup else onBack,
    ) {
        Text(
            pluralStringResource(R.plurals.restore_cards, found.cards, found.cards, found.date.display()),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            when {
                found.new == 0 -> stringResource(R.string.restore_none_new)
                found.hasRoom -> pluralStringResource(R.plurals.restore_new, found.new, found.new)
                else -> stringResource(R.string.restore_no_room)
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        ProblemText(model.message?.let { stringResource(it) })
    }
}

@Composable
private fun Restored(done: Restore.Done, onBack: () -> Unit) =
    BackupPage(R.string.backup_restore, onBack, stringResource(R.string.restore_done), onButton = onBack) {
        Text(
            pluralStringResource(R.plurals.restore_added, done.added, done.added),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleLarge,
        )
        if (done.skipped > 0) {
            Text(pluralStringResource(R.plurals.restore_skipped, done.skipped, done.skipped), style = MaterialTheme.typography.bodyLarge)
        }
    }

/** The second choice on the first screen, and on the lock screen when the saved cards are damaged. */
@Composable
fun RestoreButton(modifier: Modifier = Modifier, onClick: () -> Unit) = TextButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp)) {
    Text(stringResource(R.string.backup_restore), style = MaterialTheme.typography.titleMedium)
}

/**
 * Opens the file picker and shows how a backup or restore went. It is on every screen, because the
 * picker locks the app and so removes the page that asked for it. It never says anything about cards.
 */
@Composable
fun BackupNotices(model: AppModel) {
    val new = rememberLauncherForActivityResult(CreateDocument("application/octet-stream"), model::saveBackup)
    val existing = rememberLauncherForActivityResult(OpenDocument(), model::readBackup)
    LaunchedEffect(model.picker) {
        val picker = model.picker ?: return@LaunchedEffect
        model.pickerOpened()
        try {
            when (picker) {
                FilePicker.NEW -> new.launch("CardPotli ${LocalDate.now()}.cardpotli")
                FilePicker.EXISTING -> existing.launch(arrayOf("*/*")) // Other apps do not know the file type.
            }
        } catch (_: ActivityNotFoundException) {
            model.pickerMissing()
        }
    }
    LifecycleStartEffect(Unit) {
        model.dropOldRestore()
        onStopOrDispose { }
    }

    val state = model.state
    val waitsForUnlock = state is AppState.Locked && state.problem != LockProblem.Damaged
    when {
        model.isSavingBackup -> Banner(R.string.backup_saving)
        waitsForUnlock && model.restore == Restore.Reading -> Banner(R.string.restore_reading)
        waitsForUnlock && model.restore != null -> Banner(R.string.restore_unlock)
    }
    model.notices.firstOrNull()?.let { notice ->
        AlertDialog(
            onDismissRequest = model::clearNotice,
            confirmButton = { TextButton(model::clearNotice) { Text(stringResource(R.string.key_ok)) } },
            title = { Text(stringResource(notice.title)) },
            text = { Text(stringResource(notice.text), style = MaterialTheme.typography.bodyLarge) },
        )
    }
}

/** A line at the top that lets touches through, so that the app can be unlocked and used below it. */
@Composable
private fun Banner(@StringRes text: Int) = Box(Modifier.fillMaxSize().safeDrawingPadding().padding(ScreenMargin), Alignment.TopCenter) {
    Text(
        stringResource(text),
        Modifier.background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun BackupPage(
    @StringRes title: Int,
    onBack: () -> Unit,
    button: String,
    enabled: Boolean = true,
    onButton: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = Page {
    TopBar(stringResource(title), onBack)
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
    WideButton(button, Modifier.padding(ScreenMargin), enabled, onButton)
}

@Composable
private fun Point(@StringRes title: Int, @StringRes text: Int) = SettingRow(stringResource(title), stringResource(text), end = {})

@Composable
private fun MutedText(text: String) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

private const val CODE_LENGTH = 28
