package cardpotli.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

/** The bar with the four main screens, and the + that stands in its notch. On a low screen it runs down the side. */
@Composable
fun TabBar(selected: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit) {
    if (isLowScreen()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).selectableGroup(), horizontalAlignment = Alignment.CenterHorizontally) {
            for (tab in Tab.entries) {
                if (tab == Tab.SEARCH) AddButton(onAdd)
                TabItem(tab, tab == selected, Modifier.fillMaxWidth()) { onSelect(tab) }
            }
        }
    } else {
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            Row(Modifier.fillMaxWidth().padding(top = NOTCH_LIFT, start = TABS_MARGIN, end = TABS_MARGIN).selectableGroup()) {
                for (tab in Tab.entries) {
                    if (tab == Tab.SEARCH) Spacer(Modifier.weight(1f))
                    TabItem(tab, tab == selected, Modifier.weight(1f)) { onSelect(tab) }
                }
            }
            AddButton(onAdd)
        }
    }
}

@Composable
private fun AddButton(onAdd: () -> Unit) {
    val cloth = LocalCloth.current
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val hasFocus by touches.collectIsFocusedAsState()
    val press by animateFloatAsState(if (isPressed) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 900f), label = "press")
    Box(
        Modifier.size(52.dp).graphicsLayer {
            scaleX = 1 - 0.1f * press
            scaleY = scaleX
            rotationZ = 90 * press
        }.drawBehind {
            drawCircle(Brush.verticalGradient(listOf(lerp(cloth.cord, Color.White, 0.3f), cloth.cord)))
            if (hasFocus) drawCircle(Color.White, style = Stroke(3.dp.toPx()))
        }.clickable(touches, null, role = Role.Button, onClick = onAdd),
        Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_card), Modifier.size(26.dp), cloth.dark) }
}

@Composable
private fun TabItem(tab: Tab, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val colour = if (isSelected) colours.onSurface else colours.onSurfaceVariant
    val jump = remember { Animatable(0f) }
    LaunchedEffect(isSelected) {
        if (isSelected && jump.value == 0f) jump.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 700f), initialVelocity = -90f)
    }
    Column(
        modifier.heightIn(min = 60.dp).selectable(isSelected, null, null, role = Role.Tab, onClick = onClick)
            .padding(top = 9.dp, bottom = 7.dp),
        Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(if (isSelected) tab.filledIcon else tab.icon),
            null,
            Modifier.graphicsLayer { translationY = jump.value.dp.toPx() }.size(22.dp),
            colour,
        )
        // Larger letters would cut the words. The icon and what a screen reader says stay the same.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
            Text(
                stringResource(tab.label),
                color = colour,
                fontWeight = if (isSelected) FontWeight.Bold else null,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
