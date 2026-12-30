package cardpotli.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cardpotli.app.CardFace
import cardpotli.core.card.CardCategories

@Composable
fun CategoriesScreen(faces: List<CardFace>, onOpen: (String) -> Unit) = Column {
    for (category in (CardCategories.BUILT_IN + faces.map { it.card.category }).distinct()) {
        TextButton({ onOpen(category) }) { Text(category) }
    }
}
