package cardpotli.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cardpotli.app.AppModel
import cardpotli.app.AppState

private sealed interface Place {
    data object Cards : Place
    data class Detail(val id: String) : Place
    data class Edit(val id: String?) : Place
}

@Composable
fun CardPotliApp(model: AppModel) = CardPotliTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        when (val state = model.state) {
            AppState.FirstRun -> FirstRun(model)

            is AppState.Locked -> LockScreen(model, state.problem)

            AppState.NeedsNewPin -> NewPin(model)

            is AppState.Open ->
                if (state.codeToWriteDown != null) {
                    WriteDownCode(state.codeToWriteDown, model::confirmCodeWrittenDown)
                } else {
                    OpenApp(model, state)
                }
        }
    }
}

/** Locking removes this from the screen, so reopening always starts at the list. */
@Composable
private fun OpenApp(model: AppModel, state: AppState.Open) {
    var place: Place by remember { mutableStateOf(Place.Cards) }
    val current = place

    // Edit goes back to the details it came from, or to the list for a new card.
    fun back() {
        place = if (current is Place.Edit && current.id != null) Place.Detail(current.id) else Place.Cards
    }
    BackHandler(enabled = current != Place.Cards, onBack = ::back)

    when (current) {
        Place.Cards -> CardsScreen(
            model,
            state.faces,
            onOpen = { place = Place.Detail(it) },
            onAdd = { place = Place.Edit(null) },
        )

        is Place.Detail -> state.faces.firstOrNull { it.card.id == current.id }?.let {
            CardDetailScreen(model, it, onBack = ::back, onEdit = { place = Place.Edit(current.id) })
        }

        is Place.Edit -> EditCardScreen(
            model,
            state.faces.firstOrNull { it.card.id == current.id }?.card,
            onBack = ::back,
            onSaved = { place = Place.Detail(it) },
        )
    }
}
