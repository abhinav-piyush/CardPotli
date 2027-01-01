package cardpotli.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState
import cardpotli.core.card.Card
import cardpotli.core.card.CardCategories
import cardpotli.core.card.CardLock
import cardpotli.core.card.OpenedCard
import cardpotli.core.vault.PinRules
import kotlinx.coroutines.delay

/** Where the user is. Card ids are random and say nothing about a card. */
private sealed interface Place {
    /** All cards, or those in one [category], beginning at [cardId]. */
    data class Wallet(val category: String? = null, val cardId: String? = null) : Place
    data object Categories : Place
    data object Search : Place
    data object Settings : Place

    /** [opened] is set for a card with its own lock, which the user has just opened. */
    class EditCard(val id: String?, val opened: OpenedCard? = null) : Place
    class LockCard(val id: String, val opened: OpenedCard?) : Place

    /** Makes a new category if [name] is null. */
    data class EditCategory(val name: String?) : Place
    data class SettingsPage(val page: SettingPage) : Place
}

private val Place.tab get() = when (this) {
    is Place.Wallet -> if (category == null) Tab.WALLET else Tab.CATEGORIES
    Place.Categories -> Tab.CATEGORIES
    Place.Search -> Tab.SEARCH
    Place.Settings -> Tab.SETTINGS
    else -> null
}

private enum class Arrival { FORWARD, BACK }

/** Long enough to read both parts of the hint twice. */
private const val HINT_MS = 7_000L

/** Screens that open from Settings and cover the bar. */
enum class SettingPage { CHANGE_PIN, SECOND_PASSWORD, RECOVERY_CODE, BACKUP, RESTORE, LICENCES }

@Composable
fun CardPotliApp(model: AppModel) = CardPotliTheme(model.look) {
    val scope = rememberCoroutineScope()
    val potli = remember { PotliState(scope) }
    CompositionLocalProvider(LocalPotli provides potli) {
        Box(Modifier.fillMaxSize()) {
            Backdrop()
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
}

/** Locking removes this from the screen, so reopening starts at the wallet, with the same card if it was a moment ago. */
@Composable
private fun OpenApp(model: AppModel, state: AppState.Open) {
    val out = rememberOpenCard(model, state)
    var place: Place by remember {
        val left = model.takeLeftCard()
        val card = state.faces.firstOrNull { it.card.id == left?.id }?.card
        // A password that is needed first would cover the wallet, so such a card waits for a tap.
        if (card != null && left?.isTurned == true && (card.lock == null || !state.secretsLocked)) out.lift(card)
        mutableStateOf(Place.Wallet(cardId = card?.id))
    }
    var cameFrom: Place by remember { mutableStateOf(Place.Wallet()) }
    var arrival by remember { mutableStateOf<Arrival?>(null) }
    val query = rememberTextFieldState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    val current = place

    fun go(to: Place, back: Boolean = false) {
        out.putBack()
        arrival = if (back) Arrival.BACK else Arrival.FORWARD
        place = to
    }

    fun openForm(form: Place, cardId: String?) {
        cameFrom = if (current is Place.Wallet) Place.Wallet(current.category, cardId) else current
        go(form)
    }

    /** Back to where a form was opened, with the card that was out. */
    fun leaveForm(cardId: String?, opened: OpenedCard? = null) {
        go(cameFrom, back = true)
        (model.state as? AppState.Open)?.faces?.firstOrNull { it.card.id == cardId }?.let { out.lift(it.card, opened) }
    }

    fun back() = when (current) {
        is Place.EditCard -> leaveForm(current.id, current.opened)
        is Place.LockCard -> leaveForm(current.id)
        is Place.EditCategory -> go(if (current.name == null) Place.Categories else Place.Wallet(current.name), back = true)
        is Place.SettingsPage -> go(Place.Settings, back = true)
        is Place.Wallet -> go(Place.Categories, back = true)
        else -> go(Place.Wallet(), back = true)
    }
    SwipeBack(enabled = current !is Place.Wallet || current.category != null, onBack = ::back)

    when (current) {
        is Place.EditCard -> EditCardScreen(
            model,
            state,
            state.faces.firstOrNull { it.card.id == current.id }?.card,
            current.opened,
            onBack = ::back,
            onSaved = { id ->
                // The category that the form was opened from, unless the saved card is no longer in it.
                val category = (model.state as? AppState.Open)?.faces?.firstOrNull { it.card.id == id }?.card?.category
                cameFrom = Place.Wallet((cameFrom as? Place.Wallet)?.category?.takeIf { it == category }, id)
                // A new card, or one with its own lock, shows where it is in the wallet instead.
                leaveForm(id.takeIf { current.id != null && current.opened == null })
            },
        )

        is Place.LockCard -> state.faces.firstOrNull { it.card.id == current.id }?.let {
            CardLockScreen(model, it.card, current.opened, ::back)
        }

        is Place.EditCategory -> EditCategoryScreen(
            model,
            state,
            current.name,
            onBack = ::back,
            onSaved = { go(Place.Wallet(it), back = true) },
            onDeleted = { go(Place.Categories, back = true) },
        )

        is Place.SettingsPage -> SettingPageScreen(current.page, model, state, onBack = ::back)

        else -> TabsPage(model, state, current, out, query, arrival, { go(it) }, ::openForm, ::back)
    }
}

/** The four main screens and the cards of one category. The bar stays while they change. */
@Composable
private fun TabsPage(
    model: AppModel,
    state: AppState.Open,
    current: Place,
    out: OpenCard,
    query: TextFieldState,
    arrival: Arrival?,
    go: (Place) -> Unit,
    openForm: (Place, String?) -> Unit,
    onBack: () -> Unit,
) {
    val tab = current.tab ?: Tab.WALLET
    val face = state.faces.firstOrNull { it.card.id == out.id }
    val entry = remember(out.id) { PinEntry() }
    SwipeBack(out.isOut, out::putBack)

    // Explains the gestures each time the app is new to the user, and later for a moment when they ask.
    val isNew = remember { model.showsHints }
    var asksForHint by remember { mutableStateOf(false) }
    LaunchedEffect(asksForHint) {
        delay(HINT_MS)
        asksForHint = false
    }
    val cards = remember(state.faces, current) {
        val category = (current as? Place.Wallet)?.category
        state.faces.filter { category == null || it.card.category == category }
    }
    val showsHint = (isNew || asksForHint) && current is Place.Wallet && face == null && cards.isNotEmpty() && !isLowScreen()

    val job = when {
        face == null -> "tabs"
        out.needsItsLock(face.card) -> "card lock"
        else -> "card"
    }
    ClothPage(
        job,
        if (job == "card lock") Cloth.SHEET else Cloth.BAR,
        hasNotch = job == "tabs",
        barWidth = if (job == "card") 300.dp else 460.dp,
        sideWidth = when (job) {
            "tabs" -> 96.dp
            "card" -> 200.dp
            else -> 330.dp
        },
        beads = when (job) {
            "card lock" -> if (face?.card?.lock == CardLock.PIN) Beads.Digits(PinRules.MIN_LENGTH) { entry.size } else Beads.None
            "card" -> if (out.secrets != null) Beads.Time { out.timeLeft } else Beads.None
            else -> Beads.Tab(tab.place, PLACES_IN_BAR)
        },
        cloth = {
            if (face != null) {
                ClothForCard(model, face.card, out, entry)
            } else {
                TabBar(
                    tab,
                    onSelect = {
                        query.clearText()
                        go(
                            when (it) {
                                Tab.WALLET -> Place.Wallet()
                                Tab.CATEGORIES -> Place.Categories
                                Tab.SEARCH -> Place.Search
                                Tab.SETTINGS -> Place.Settings
                            },
                        )
                    },
                    onAdd = { openForm(Place.EditCard(null), null) },
                )
            }
        },
        above = { if (tab == Tab.SEARCH && face == null) SearchField(query) else GestureHint(showsHint, model.look.carousel) },
    ) { padding ->
        val below = @Composable { _: Card ->
            if (face != null) {
                BelowCard(
                    model,
                    face,
                    out,
                    onEdit = {
                        val opened = out.opened
                        out.gate { openForm(Place.EditCard(face.card.id, opened), face.card.id) }
                    },
                    onLockSettings = {
                        val opened = out.opened
                        out.gate { openForm(Place.LockCard(face.card.id, opened), face.card.id) }
                    },
                )
            }
        }
        key(current) {
            // After unlocking, the page is simply there when the cloth uncovers it.
            val isFirst = remember { arrival == null }
            Box(if (isFirst) Modifier else Modifier.arrive(if (arrival == Arrival.BACK) (-12).dp else 12.dp)) {
                when (current) {
                    is Place.Wallet -> WalletScreen(
                        model,
                        cards,
                        current.category,
                        current.cardId,
                        out,
                        padding,
                        onBack = if (current.category == null) null else onBack,
                        onAdd = { openForm(Place.EditCard(null), null) },
                        // Cards leave a category for Other, so Other itself has nothing to choose.
                        onEditCategory = current.category?.takeIf { it != CardCategories.OTHER }?.let { { go(Place.EditCategory(it)) } },
                        onHint = if (isNew) null else ({ asksForHint = !asksForHint }),
                        onLock = model::lockAndForget,
                        below,
                    )

                    Place.Search -> SearchScreen(state.faces, query, out, padding, model::lockAndForget, below)

                    Place.Settings -> SettingsScreen(model, state, padding, { go(Place.SettingsPage(it)) }, model::lockAndForget)

                    else -> CategoriesScreen(
                        state,
                        padding,
                        onOpen = { go(Place.Wallet(category = it)) },
                        onNew = { go(Place.EditCategory(null)) },
                        onLock = model::lockAndForget,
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
