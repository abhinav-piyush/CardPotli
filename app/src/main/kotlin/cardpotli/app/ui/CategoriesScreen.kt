package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cardpotli.app.CardFace
import cardpotli.app.R
import cardpotli.core.card.CardCategories

@Composable
fun CategoriesScreen(faces: List<CardFace>, onOpen: (String) -> Unit) = Column(
    Modifier.verticalScroll(rememberScrollState()).padding(ScreenMargin),
    Arrangement.spacedBy(20.dp),
) {
    PageTitle(stringResource(R.string.tab_categories), stringResource(R.string.categories_subtitle))
    val cards = faces.map { it.card }
    val minimum = 132.dp * LocalDensity.current.fontScale
    Tiles(CardCategories.all(cards), 12.dp, { (it / minimum).toInt().coerceAtMost(if (it >= 560.dp) 4 else 2) }) { category, modifier ->
        CategoryTile(category, cards.count { it.category == category }, modifier) { onOpen(category) }
    }
}

@Composable
private fun CategoryTile(category: String, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val isEmpty = count == 0
    Surface(
        onClick,
        modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (isEmpty) Color.Transparent else colours.surface,
        contentColor = if (isEmpty) colours.onSurfaceVariant else colours.onSurface,
        border = BorderStroke(1.dp, colours.outlineVariant),
    ) {
        Column(Modifier.heightIn(min = 124.dp).padding(16.dp), Arrangement.SpaceBetween) {
            val soft = if (isEmpty) colours.surfaceContainerHigh else colours.primaryContainer
            Box(Modifier.background(soft, MaterialTheme.shapes.extraSmall).padding(9.dp)) {
                Icon(
                    painterResource(categoryIcon(category)),
                    null,
                    Modifier.size(22.dp),
                    if (isEmpty) colours.onSurfaceVariant else colours.primary,
                )
            }
            Column(Modifier.padding(top = 12.dp)) {
                Text(category, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (isEmpty) stringResource(R.string.category_empty) else pluralStringResource(R.plurals.category_cards, count, count),
                    color = colours.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@DrawableRes
private fun categoryIcon(category: String) = when (category) {
    "Personal" -> R.drawable.ic_category_personal
    "Travel" -> R.drawable.ic_category_travel
    "Shopping" -> R.drawable.ic_category_shopping
    "Work" -> R.drawable.ic_category_work
    CardCategories.OTHER -> R.drawable.ic_category_other
    else -> R.drawable.ic_category_own
}
