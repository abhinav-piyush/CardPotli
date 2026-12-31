package cardpotli.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.AppTheme
import cardpotli.app.Appearance
import cardpotli.app.BuildConfig
import cardpotli.app.R

@Composable
fun SettingsScreen(model: AppModel, state: AppState.Open, onOpen: (SettingPage) -> Unit) = Column(
    Modifier.verticalScroll(rememberScrollState()).padding(ScreenMargin),
    verticalArrangement = Arrangement.spacedBy(24.dp),
) {
    PageTitle(stringResource(R.string.tab_settings), stringResource(R.string.settings_subtitle))
    AppearanceSettings(model)
    SecuritySettings(state, onOpen)
    BackupSettings(model, onOpen)
    AboutSettings(onOpen)
}

/** A titled group of rows on one surface. */
@Composable
fun SettingsGroup(title: String, rows: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
        title,
        Modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
    )
    Surface(shape = MaterialTheme.shapes.medium) { Column(content = rows) }
}

/** One setting. [end] is what stands at the right: a value, a switch, or an arrow when it opens a page. */
@Composable
fun SettingRow(
    title: String,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    end: @Composable () -> Unit = { Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    end()
}

@Composable
private fun AppearanceSettings(model: AppModel) = SettingsGroup(stringResource(R.string.settings_appearance)) {
    val look = model.look
    val modes = stringArrayResource(R.array.appearances)
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(20.dp)) {
        Choice(R.string.settings_theme) {
            val minimum = 120.dp * LocalDensity.current.fontScale
            Tiles(AppTheme.entries, 8.dp, { if (it / 4 >= minimum) 4 else (it / minimum).toInt().coerceAtMost(2) }) { theme, modifier ->
                // Each tile is drawn with its own theme, so it shows the real colours.
                CardPotliTheme(look.copy(theme = theme)) {
                    ThemeTile(theme, theme == look.theme, modifier) { model.changeLook(look.copy(theme = theme)) }
                }
            }
        }
        Choice(R.string.settings_mode) {
            Segments(Appearance.entries, look.appearance, { model.changeLook(look.copy(appearance = it)) }) { modes[it.ordinal] }
        }
        Choice(R.string.settings_view) {
            Segments(listOf(false, true), look.carousel, { model.changeLook(look.copy(carousel = it)) }) {
                stringResource(if (it) R.string.settings_carousel else R.string.settings_stack)
            }
        }
    }
}

@Composable
private fun Choice(@StringRes title: Int, options: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    options()
}

@Composable
private fun ThemeTile(theme: AppTheme, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Column(
        modifier.clip(shape).background(colours.background)
            .border(if (isSelected) 2.dp else 1.dp, if (isSelected) colours.primary else colours.outlineVariant, shape)
            .selectable(isSelected, role = Role.RadioButton, onClick = onClick).padding(12.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            for (colour in listOf(colours.primary, colours.primaryContainer, colours.surface)) {
                Box(
                    Modifier.padding(end = 6.dp).size(22.dp).background(colour, CircleShape).border(
                        1.dp,
                        colours.outlineVariant,
                        CircleShape,
                    ),
                )
            }
            Spacer(Modifier.weight(1f))
            if (isSelected) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    null,
                    Modifier.size(22.dp).background(colours.primary, CircleShape).padding(3.dp),
                    colours.onPrimary,
                )
            }
        }
        Text(stringArrayResource(R.array.themes)[theme.ordinal], color = colours.onBackground, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun AboutSettings(onOpen: (SettingPage) -> Unit) = SettingsGroup(stringResource(R.string.settings_about)) {
    SettingRow(stringResource(R.string.settings_version), BuildConfig.VERSION_NAME, end = {})
    SettingRow(stringResource(R.string.settings_offline), stringResource(R.string.settings_offline_detail), end = {})
    SettingRow(stringResource(R.string.settings_project), stringResource(R.string.settings_project_address), end = {})
    SettingRow(stringResource(R.string.licences), onClick = { onOpen(SettingPage.LICENCES) })
}
