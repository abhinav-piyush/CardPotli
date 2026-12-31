package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cardpotli.app.R

enum class Tab(@param:DrawableRes val icon: Int, @param:DrawableRes val filledIcon: Int, @param:StringRes val label: Int) {
    WALLET(R.drawable.ic_tab_wallet, R.drawable.ic_tab_wallet_on, R.string.tab_wallet),
    CATEGORIES(R.drawable.ic_tab_categories, R.drawable.ic_tab_categories_on, R.string.tab_categories),
    SEARCH(R.drawable.ic_search, R.drawable.ic_tab_search_on, R.string.tab_search),
    SETTINGS(R.drawable.ic_tab_settings, R.drawable.ic_tab_settings_on, R.string.tab_settings),
    ;

    /** The place in the bar, where the + is in the middle. */
    val place get() = if (this < SEARCH) ordinal else ordinal + 1
}

/** The + and the four tabs. */
const val PLACES_IN_BAR = 5

/**
 * The bar with the four main screens and the + in the middle. On a low screen it runs down the side. A [backupHint] puts
 * a dot on Settings.
 */
@Composable
fun TabBar(selected: Tab, @StringRes backupHint: Int?, onSelect: (Tab) -> Unit, onAdd: () -> Unit) {
    val items: @Composable (Modifier) -> Unit = { item ->
        for (tab in Tab.entries) {
            if (tab == Tab.SEARCH) Box(item, Alignment.Center) { AddButton(onAdd) }
            TabItem(tab, tab == selected, backupHint.takeIf { tab == Tab.SETTINGS }, item) { onSelect(tab) }
        }
    }
    if (isLowScreen()) {
        Column(Modifier.fillMaxWidth().selectableGroup()) { items(Modifier.fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            items(Modifier.weight(1f))
        }
    }
}

@Composable
private fun AddButton(onAdd: () -> Unit) = ChunkyButton(onAdd, Modifier.padding(vertical = 2.dp).size(56.dp, 54.dp), padding = 0.dp) {
    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_card), Modifier.size(26.dp))
}

@Composable
private fun TabItem(tab: Tab, isSelected: Boolean, @StringRes note: Int?, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val colour = if (isSelected) colours.onSurface else colours.onSurfaceVariant
    val cord = LocalCloth.current.cord
    val jump = remember { Animatable(0f) }
    LaunchedEffect(isSelected) {
        if (isSelected && jump.value == 0f) jump.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 700f), initialVelocity = -90f)
    }
    val spoken = note?.let { stringResource(tab.label) + ", " + stringResource(it) }
    Column(
        modifier.heightIn(min = 56.dp).selectable(isSelected, null, null, role = Role.Tab, onClick = onClick).padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { if (spoken != null) contentDescription = spoken },
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        val dot = if (note != null) {
            Modifier.drawBehind { drawCircle(cord, 4.5.dp.toPx(), center.copy(x = size.width + 1.dp.toPx(), y = 2.dp.toPx())) }
        } else {
            Modifier
        }
        Icon(
            painterResource(if (isSelected) tab.filledIcon else tab.icon),
            null,
            Modifier.graphicsLayer { translationY = jump.value.dp.toPx() }.then(dot).size(24.dp),
            colour,
        )
        // Larger letters would cut the words. The icon and what a screen reader says stay the same.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
            Text(
                stringResource(tab.label),
                color = colour,
                fontWeight = if (isSelected) FontWeight.Bold else null,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
