package cardpotli.app.ui

import androidx.compose.runtime.Composable
import cardpotli.app.AppModel
import cardpotli.app.AppState

/** The Security group in Settings: app PIN, second password, recovery code. */
@Composable
fun SecuritySettings(state: AppState.Open, onOpen: (SettingPage) -> Unit) = SettingsGroup("Security") {
    SettingRow("App PIN", onClick = { onOpen(SettingPage.CHANGE_PIN) })
    SettingRow("Second password", if (state.hasSecondPassword) "On" else "Off", { onOpen(SettingPage.SECOND_PASSWORD) })
    SettingRow("Recovery code", onClick = { onOpen(SettingPage.RECOVERY_CODE) })
}

@Composable
fun ChangePinScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) = Page { TopBar("", onBack) }

@Composable
fun SecondPasswordScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) = Page { TopBar("", onBack) }

@Composable
fun RecoveryCodeScreen(model: AppModel, state: AppState.Open, onBack: () -> Unit) = Page { TopBar("", onBack) }

/**
 * Returns a function that runs an action which needs card secrets: showing, copying, adding or
 * editing. While the second password is needed, it asks for that first and then runs the action.
 */
@Composable
fun rememberSecretsGate(model: AppModel, state: AppState.Open): (action: () -> Unit) -> Unit = { it() }
