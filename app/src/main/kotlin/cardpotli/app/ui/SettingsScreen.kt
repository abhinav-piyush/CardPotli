package cardpotli.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.app.R

@Composable
fun SettingsScreen(model: AppModel, state: AppState.Open, onOpen: (SettingPage) -> Unit) = Column(
    Modifier.verticalScroll(rememberScrollState()).padding(ScreenMargin),
    verticalArrangement = Arrangement.spacedBy(24.dp),
) {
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
private fun AppearanceSettings(model: AppModel) = SettingsGroup("Appearance") {
    SettingRow("Theme", model.look.theme.name, {
        val themes = cardpotli.app.AppTheme.entries
        model.changeLook(model.look.copy(theme = themes[(model.look.theme.ordinal + 1) % themes.size]))
    })
}

@Composable
private fun AboutSettings(onOpen: (SettingPage) -> Unit) = SettingsGroup("About") {
    SettingRow("Licences", onClick = { onOpen(SettingPage.LICENCES) })
}

@Composable
fun LicencesScreen(onBack: () -> Unit) = Page { TopBar("", onBack) }
