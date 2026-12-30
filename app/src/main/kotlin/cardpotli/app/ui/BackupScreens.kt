package cardpotli.app.ui

import androidx.compose.runtime.Composable
import cardpotli.app.AppModel
import cardpotli.app.AppState

/** The Backup group in Settings. */
@Composable
fun BackupSettings(model: AppModel, onOpen: (SettingPage) -> Unit) = SettingsGroup("Backup") {
    SettingRow("Create a backup", onClick = { onOpen(SettingPage.BACKUP) })
    SettingRow("Restore from a backup", onClick = { onOpen(SettingPage.RESTORE) })
}

@Composable
fun BackupScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) = Page { TopBar("", onBack) }

@Composable
fun RestoreScreen(model: AppModel, onBack: () -> Unit) = Page { TopBar("", onBack) }
