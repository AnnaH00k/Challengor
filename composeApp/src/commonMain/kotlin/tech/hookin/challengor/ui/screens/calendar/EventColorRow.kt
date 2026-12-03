package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.ColorPickerSheet

private val RainbowColors = List(7) { Color.hsl(it * 60f % 360f, 0.75f, 0.55f) }

/**
 * An event's colour choices as dots: the default ([defaultColor]: the task's challenge colour or the
 * theme's), the palette, and a rainbow dot for any colour ([onCustom] opens [EventColorPicker]).
 * [selected] is the event's own colour (`null` = the default); picking a dot calls [onSelect].
 */
@Composable
internal fun EventColorRow(
    selected: Int?,
    defaultColor: Color,
    onSelect: (Int?) -> Unit,
    onCustom: () -> Unit,
    modifier: Modifier = Modifier,
    dotSize: Dp = 28.dp,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorDot(Modifier.background(defaultColor), selected == null, dotSize, "Default colour") { onSelect(null) }
        EventPalette.forEachIndexed { index, color ->
            ColorDot(Modifier.background(color), selected == index, dotSize, "Colour ${index + 1}") { onSelect(index) }
        }
        val custom = selected?.takeIf { it < 0 }?.let(::eventColor)
        val fill = if (custom != null) Modifier.background(custom) else Modifier.background(Brush.sweepGradient(RainbowColors))
        ColorDot(fill, custom != null, dotSize, "Pick any colour", onCustom)
    }
}

/** The free colour picker for an event, starting at [current]; the picked colour is stored as its ARGB value. */
@Composable
internal fun EventColorPicker(current: Color, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    ColorPickerSheet(initial = current, onPick = { onPick(it.copy(alpha = 1f).toArgb()) }, onDismiss = onDismiss)
}

@Composable
private fun ColorDot(fill: Modifier, isSelected: Boolean, size: Dp, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(if (isSelected) size + 4.dp else size)
            .clip(CircleShape)
            .then(fill)
            .border(if (isSelected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            .clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
    )
}
