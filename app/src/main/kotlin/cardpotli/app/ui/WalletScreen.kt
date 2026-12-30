package cardpotli.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.AppState

/**
 * The cards in one [category], or all of them when it is null.
 *
 * @param startAt the card to show first, for example after it was found in Search
 */
@Composable
fun WalletScreen(
    model: AppModel,
    state: AppState.Open,
    category: String?,
    startAt: String?,
    onEdit: (String) -> Unit,
    onShowAll: () -> Unit,
) {
    val faces = state.faces.filter { category == null || it.card.category == category }.sortedBy { it.card.id != startAt }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(ScreenMargin), Arrangement.spacedBy(12.dp)) {
        for (face in faces) CardFront(face.card, Modifier.clickable { onEdit(face.card.id) })
    }
}
