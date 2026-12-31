package cardpotli.app.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.AppTheme
import cardpotli.app.Appearance
import cardpotli.app.BackupCoverage
import cardpotli.app.BuildConfig
import cardpotli.app.R

@Composable
fun SettingsScreen(model: AppModel, state: AppState.Open, padding: PaddingValues, onOpen: (SettingPage) -> Unit, onLock: () -> Unit) =
    Column(Modifier.fillMaxSize().padding(padding.withoutBottom()), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(stringResource(R.string.tab_settings)) { LockAction(onLock) }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(padding.onlyBottom()).widthIn(max = 560.dp)
                .padding(horizontal = ScreenMargin, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (state.faces.isNotEmpty()) BackupNotice(model) { onOpen(SettingPage.BACKUP) }
            LookSettings(model)
            SecuritySettings(state, onOpen)
            BackupSettings(model, onOpen)
            AboutSettings(onOpen)
        }
    }

/** A titled group of rows. */
@Composable
fun SettingsGroup(title: String, rows: @Composable ColumnScope.() -> Unit) = Column {
    Text(
        title,
        Modifier.padding(bottom = 2.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
    )
    rows()
}

/** One setting, with its [value] at the right. It has an arrow if it opens a page. */
@Composable
fun SettingRow(title: String, detail: String? = null, value: String? = null, onClick: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 50.dp).padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, color = muted, style = MaterialTheme.typography.bodyMedium)
    }
    if (value != null) Text(value, color = muted, style = MaterialTheme.typography.bodyMedium)
    if (onClick != null) Icon(painterResource(R.drawable.ic_next), null, Modifier.size(18.dp), muted)
}

/** Comes first while cards could be lost with the phone. */
@Composable
private fun BackupNotice(model: AppModel, onBackup: () -> Unit) {
    val coverage = model.backupCoverage
    if (coverage == BackupCoverage.CURRENT || model.isSavingBackup) return
    val isMissing = coverage == BackupCoverage.NONE
    val texts = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(
                stringResource(if (isMissing) R.string.backup_none else R.string.backup_changed),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(if (isMissing) R.string.backup_none_text else R.string.backup_changed_text),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            texts(Modifier)
            WideButton(stringResource(R.string.backup_now), onClick = onBackup)
        }
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            texts(Modifier.weight(1f))
            ChunkyButton(onBackup) { Text(stringResource(R.string.backup_now), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun LookSettings(model: AppModel) = SettingsGroup(stringResource(R.string.settings_appearance)) {
    val look = model.look
    val names = stringArrayResource(R.array.themes)
    val isDark = when (look.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
    Tiles(AppTheme.entries, 4.dp, { columns }) { theme, modifier ->
        PouchChoice(names[theme.ordinal], theme.cloth(isDark), theme == look.theme, modifier) { model.changeLook(look.copy(theme = theme)) }
    }
    val modes = stringArrayResource(R.array.appearances)
    Choice(R.string.settings_mode) {
        Segments(Appearance.entries, look.appearance, { model.changeLook(look.copy(appearance = it)) }, it) { mode -> modes[mode.ordinal] }
    }
    Choice(R.string.settings_view) {
        Segments(listOf(false, true), look.carousel, { model.changeLook(look.copy(carousel = it)) }, it) { isCarousel ->
            stringResource(if (isCarousel) R.string.settings_carousel else R.string.settings_stack)
        }
    }
}

/** A setting with its options beside it, or below it when the text is large. */
@Composable
private fun Choice(@StringRes title: Int, options: @Composable (Modifier) -> Unit) {
    val text = @Composable { modifier: Modifier -> Text(stringResource(title), modifier, style = MaterialTheme.typography.bodyLarge) }
    if (LocalDensity.current.fontScale > 1.15f) {
        Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
            text(Modifier)
            options(Modifier)
        }
    } else {
        Row(Modifier.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            text(Modifier.weight(1f))
            options(Modifier.width(IntrinsicSize.Max))
        }
    }
}

/** A theme as a small potli of its cloth. */
@Composable
private fun PouchChoice(name: String, cloth: ClothColours, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val size by animateFloatAsState(if (isSelected) 1f else 0.82f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "pouch")
    Column(
        modifier.selectable(isSelected, null, null, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Canvas(
            Modifier.size(56.dp).graphicsLayer {
                scaleX = size
                scaleY = size
            },
        ) {
            scale(this.size.width / 48f, Offset.Zero) {
                drawPath(pouchTop, cloth.dark)
                drawPath(pouchBody, cloth.cloth)
                drawLine(cloth.cord, Offset(17f, 18.5f), Offset(31f, 18.5f), 3f, StrokeCap.Round)
                if (isSelected) drawPath(pouchTick, Color.White, style = Stroke(3f, cap = StrokeCap.Round))
            }
        }
        Text(
            name,
            color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isSelected) FontWeight.Bold else null,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** On a square of 48 by 48. */
private val pouchTop = Path().apply {
    moveTo(18f, 19f)
    quadraticTo(17f, 12f, 12f, 6f)
    quadraticTo(15.5f, 2.5f, 18f, 5f)
    quadraticTo(21f, 1.5f, 24f, 4.5f)
    quadraticTo(27f, 1.5f, 30f, 5f)
    quadraticTo(32.5f, 2.5f, 36f, 6f)
    quadraticTo(31f, 12f, 30f, 19f)
    close()
}
private val pouchBody = Path().apply {
    moveTo(18f, 18.5f)
    cubicTo(8f, 24f, 3f, 32f, 3f, 39f)
    cubicTo(3f, 46f, 10f, 47f, 24f, 47f)
    cubicTo(38f, 47f, 45f, 46f, 45f, 39f)
    cubicTo(45f, 32f, 40f, 24f, 30f, 18.5f)
    close()
}
private val pouchTick = Path().apply {
    moveTo(18f, 34f)
    lineTo(22.5f, 38.5f)
    lineTo(31f, 29.5f)
}

@Composable
private fun AboutSettings(onOpen: (SettingPage) -> Unit) = SettingsGroup(stringResource(R.string.settings_about)) {
    SettingRow(stringResource(R.string.settings_offline), stringResource(R.string.settings_offline_detail))
    SettingRow(stringResource(R.string.settings_project), stringResource(R.string.settings_project_address))
    SettingRow(stringResource(R.string.licences), onClick = { onOpen(SettingPage.LICENCES) })
    SettingRow(stringResource(R.string.settings_version), value = BuildConfig.VERSION_NAME)
}
