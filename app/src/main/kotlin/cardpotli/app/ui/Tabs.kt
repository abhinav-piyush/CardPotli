package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cardpotli.app.R

enum class Tab(@param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    WALLET(R.drawable.ic_wallet, R.string.tab_wallet),
    CATEGORIES(R.drawable.ic_categories, R.string.tab_categories),
    SEARCH(R.drawable.ic_search, R.string.tab_search),
    SETTINGS(R.drawable.ic_settings, R.string.tab_settings),
}

/** The four main screens with their bar: at the bottom, or on the left when the screen is low. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabsPage(selected: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit, onLock: () -> Unit, content: @Composable () -> Unit) {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    if (height >= 480.dp) {
        Column {
            val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
            // The keyboard needs the room, so the bar makes way for it.
            val showBar = !WindowInsets.isImeVisible
            Box(Modifier.weight(1f).then(if (showBar) Modifier.consumeWindowInsets(bottom) else Modifier)) {
                Page {
                    AppHeader(onLock)
                    content()
                }
            }
            if (showBar) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(bottom).heightIn(min = 68.dp),
                    Arrangement.SpaceEvenly,
                    Alignment.CenterVertically,
                ) {
                    val item = Modifier.weight(1f)
                    for (tab in Tab.entries) {
                        if (tab == Tab.SEARCH) Box(item, Alignment.Center) { AddButton(onAdd) }
                        TabItem(tab, tab == selected, item) { onSelect(tab) }
                    }
                }
            }
        }
    } else {
        Row {
            val start = WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
            Column(
                Modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(start.only(WindowInsetsSides.Start))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                    .verticalScroll(rememberScrollState()).widthIn(min = 80.dp, max = 112.dp),
                Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                for (tab in Tab.entries) {
                    if (tab == Tab.SEARCH) AddButton(onAdd)
                    TabItem(tab, tab == selected, Modifier.fillMaxWidth()) { onSelect(tab) }
                }
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f).consumeWindowInsets(start)) {
                Page(maxWidth = 720.dp) {
                    AppHeader(onLock)
                    content()
                }
            }
        }
    }
}

@Composable
private fun AppHeader(onLock: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = ScreenMargin, end = 8.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.background(colours.primaryContainer, MaterialTheme.shapes.extraSmall).padding(6.dp)) {
        Icon(painterResource(R.drawable.ic_wallet), null, Modifier.size(18.dp), colours.primary)
    }
    Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    ActionIcon(R.drawable.ic_lock, stringResource(R.string.lock_now), onLock)
}

@Composable
private fun AddButton(onAdd: () -> Unit) = FilledIconButton(onAdd, Modifier.size(52.dp), shape = MaterialTheme.shapes.medium) {
    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_card))
}

@Composable
private fun TabItem(tab: Tab, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val colour = if (isSelected) colours.primary else colours.onSurfaceVariant
    Column(
        modifier.heightIn(min = 60.dp).selectable(isSelected, role = Role.Tab, onClick = onClick).padding(vertical = 6.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        val icon = if (isSelected) Modifier.background(colours.primaryContainer, MaterialTheme.shapes.extraSmall) else Modifier
        Icon(painterResource(tab.icon), null, icon.padding(horizontal = 14.dp, vertical = 5.dp).size(22.dp), colour)
        // Larger letters would cut the words. The icon and what a screen reader says stay the same.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
            Text(
                stringResource(tab.label),
                color = colour,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
