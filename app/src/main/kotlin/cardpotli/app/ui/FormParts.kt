package cardpotli.app.ui

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cardpotli.core.card.CardLimits

/** True when content and a keyboard don't fit below each other, as on a phone held sideways. */
@Composable
fun isLowScreen() = windowHeight() < 480.dp

@Composable
fun windowHeight(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

@Composable
fun FieldLabel(@StringRes text: Int, modifier: Modifier = Modifier) =
    Text(stringResource(text), modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)

/** The frame of every field in a form, with a [problem] below it. */
@Composable
private fun FieldFrame(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    problem: String? = null,
    end: @Composable () -> Unit = {},
    value: @Composable () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val line = when {
        problem != null -> colours.error
        isActive -> colours.primary
        else -> colours.outline
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(colours.surface)
                .border(if (isActive) 2.dp else 1.dp, line, MaterialTheme.shapes.small).then(modifier).heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    label,
                    color = if (isActive) colours.primary else colours.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                value()
            }
            end()
        }
        if (problem != null) {
            Text(
                problem,
                Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = colours.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Looks like a text field, but takes its digits from our own keypad. */
@Composable
fun DigitBox(
    @StringRes label: Int,
    value: String,
    @StringRes hint: Int,
    problem: String?,
    isActive: Boolean,
    onClick: () -> Unit,
    end: @Composable () -> Unit = {},
) = FieldFrame(
    stringResource(label),
    isActive,
    Modifier.clickable(role = Role.Button, onClick = onClick).semantics { selected = isActive },
    problem,
    end,
) {
    val colours = MaterialTheme.colorScheme
    Text(
        value.ifEmpty { stringResource(hint) },
        color = if (value.isEmpty()) colours.onSurfaceVariant else colours.onSurface,
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** The caller must keep [state] in memory only. `rememberTextFieldState` would let Android save card data. */
@Composable
fun TextBox(
    state: TextFieldState,
    @StringRes label: Int,
    @StringRes hint: Int,
    keyboard: KeyboardOptions,
    modifier: Modifier = Modifier,
    limit: Int = CardLimits.TEXT,
) {
    CountsAsUse(state)
    var isActive by remember { mutableStateOf(false) }
    val colours = MaterialTheme.colorScheme
    BasicTextField(
        state,
        modifier.fillMaxWidth().onFocusChanged { isActive = it.isFocused },
        inputTransformation = InputTransformation.maxLengthTrim(limit),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colours.onSurface),
        keyboardOptions = keyboard,
        lineLimits = if (limit <= CardLimits.TEXT) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        cursorBrush = SolidColor(colours.primary),
        decorator = { input ->
            FieldFrame(stringResource(label), isActive) {
                Box {
                    if (state.text.isEmpty()) {
                        Text(stringResource(hint), color = colours.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    }
                    input()
                }
            }
        },
    )
}

/** Tiles of equal size in as many [columns] as suit the width. */
@Composable
fun <T> Tiles(items: List<T>, gap: Dp, columns: (width: Dp) -> Int, tile: @Composable (T, Modifier) -> Unit) = BoxWithConstraints {
    val count = columns(maxWidth).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(count)) {
            Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(gap)) {
                for (item in row) tile(item, Modifier.weight(1f).fillMaxHeight())
                repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A choice between a few short options side by side. The mark slides to the one that is tapped. */
@Composable
fun <T> Segments(options: List<T>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, name: @Composable (T) -> String) {
    val colours = MaterialTheme.colorScheme
    val place by animateFloatAsState(options.indexOf(selected).toFloat(), spring(0.75f, 500f), label = "segment")
    val isLeftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    Row(
        modifier.fillMaxWidth().drawBehind {
            val inset = 4.dp.toPx()
            drawRoundRect(colours.surfaceContainerHigh, cornerRadius = CornerRadius(16.dp.toPx()))
            val width = size.width / options.size
            val left = (if (isLeftToRight) place else options.lastIndex - place) * width + inset
            drawRoundRect(
                colours.primary,
                Offset(left, inset),
                Size(width - 2 * inset, size.height - 2 * inset),
                CornerRadius(12.dp.toPx()),
            )
        }.selectableGroup(),
    ) {
        for (option in options) {
            val isSelected = option == selected
            val colour by animateColorAsState(if (isSelected) colours.onPrimary else colours.onSurfaceVariant, label = "segment text")
            Box(
                Modifier.weight(1f).selectable(isSelected, null, null, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                Alignment.Center,
            ) { Text(name(option), color = colour, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
        }
    }
}
