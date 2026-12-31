package cardpotli.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cardpotli.app.AppModel
import cardpotli.app.AppState

/** Where the user is. Card ids are random and say nothing about a card. */
private sealed interface Place {
    /** All cards, or those in one [category], starting at [cardId]. */
    data class Wallet(val category: String? = null, val cardId: String? = null, val isTurned: Boolean = false) : Place
    data object Categories : Place
    data object Search : Place
    data object Settings : Place
    data class Edit(val id: String?) : Place
    data class SettingsPage(val page: SettingPage) : Place
}

/** Screens that open from Settings and cover the bottom bar. */
enum class SettingPage { CHANGE_PIN, SECOND_PASSWORD, RECOVERY_CODE, BACKUP, RESTORE, LICENCES }

@Composable
fun CardPotliApp(model: AppModel) = CardPotliTheme(model.look) {
    Surface(color = MaterialTheme.colorScheme.background) {
        when (val state = model.state) {
            AppState.FirstRun -> FirstRun(model)

            is AppState.Locked -> LockScreen(model, state.problem)

            AppState.NeedsNewPin -> NewPin(model)

            is AppState.Open ->
                if (state.codeToWriteDown != null) {
                    WriteDownCode(state.codeToWriteDown, model::confirmCodeWrittenDown)
                } else if (model.restore != null) {
                    RestoreScreen(model, onBack = model::endRestore)
                } else {
                    OpenApp(model, state)
                }
        }
        BackupNotices(model)
    }
}

/** Locking removes this from the screen, so reopening starts at the wallet, with the same card if it was a moment ago. */
@Composable
private fun OpenApp(model: AppModel, state: AppState.Open) {
    var place: Place by remember {
        val left = model.takeLeftCard()
        mutableStateOf(Place.Wallet(cardId = left?.id, isTurned = left?.isTurned == true))
    }
    var cameFrom: Place by remember { mutableStateOf(Place.Wallet()) }
    val current = place

    fun edit(id: String?) {
        cameFrom = if (current is Place.Wallet) Place.Wallet(current.category, id) else current
        place = Place.Edit(id)
    }

    fun back() {
        place = when (current) {
            is Place.Edit -> cameFrom
            is Place.SettingsPage -> Place.Settings
            is Place.Wallet -> Place.Categories
            else -> Place.Wallet()
        }
    }

    /** The category that the form was opened from, unless the saved card is no longer in it. */
    fun categoryAfterSaving(id: String): String? {
        val card = (model.state as? AppState.Open)?.faces?.firstOrNull { it.card.id == id }?.card
        return (cameFrom as? Place.Wallet)?.category?.takeIf { it == card?.category }
    }
    BackHandler(enabled = current !is Place.Wallet || current.category != null, onBack = ::back)

    when (current) {
        is Place.Edit -> EditCardScreen(
            model,
            state,
            state.faces.firstOrNull { it.card.id == current.id }?.card,
            onBack = ::back,
            onSaved = { place = Place.Wallet(categoryAfterSaving(it), it) },
        )

        is Place.SettingsPage -> SettingPageScreen(current.page, model, state, onBack = ::back)

        else -> TabsPage(
            selected = when (current) {
                Place.Categories -> Tab.CATEGORIES
                Place.Search -> Tab.SEARCH
                Place.Settings -> Tab.SETTINGS
                else -> Tab.WALLET
            },
            onSelect = {
                place = when (it) {
                    Tab.WALLET -> Place.Wallet()
                    Tab.CATEGORIES -> Place.Categories
                    Tab.SEARCH -> Place.Search
                    Tab.SETTINGS -> Place.Settings
                }
            },
            onAdd = { edit(null) },
            onLock = model::lockAndForget,
        ) {
            when (current) {
                is Place.Edit, is Place.SettingsPage -> Unit

                Place.Categories -> CategoriesScreen(state.faces, onOpen = { place = Place.Wallet(category = it) })

                Place.Search -> SearchScreen(state.faces, onOpen = { place = Place.Wallet(cardId = it) })

                Place.Settings -> SettingsScreen(model, state, onOpen = { place = Place.SettingsPage(it) })

                is Place.Wallet -> key(current) {
                    WalletScreen(
                        model,
                        state,
                        current.category,
                        current.cardId,
                        current.isTurned,
                        onAdd = { edit(null) },
                        onEdit = ::edit,
                        onShowAll = { place = Place.Wallet() },
                        onBackup = { place = Place.SettingsPage(SettingPage.BACKUP) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingPageScreen(page: SettingPage, model: AppModel, state: AppState.Open, onBack: () -> Unit) = when (page) {
    SettingPage.CHANGE_PIN -> ChangePinScreen(model, state, onBack)
    SettingPage.SECOND_PASSWORD -> SecondPasswordScreen(model, state, onBack)
    SettingPage.RECOVERY_CODE -> RecoveryCodeScreen(model, state, onBack)
    SettingPage.BACKUP -> BackupScreen(model, state, onBack)
    SettingPage.RESTORE -> RestoreScreen(model, onBack)
    SettingPage.LICENCES -> LicencesScreen(onBack)
}
