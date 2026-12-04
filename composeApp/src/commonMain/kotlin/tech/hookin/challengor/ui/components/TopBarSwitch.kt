package tech.hookin.challengor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A small switch for the dashboard's top bar: 32dp tall, short labels, the selected one filled.
 * Calendar and Explore use it instead of a full-width row, so their content gets the room.
 */
@Composable
fun <T> TopBarSwitch(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .border(1.dp, colors.outline, shape)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, entry ->
            val active = entry == selected
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (active) colors.primary else colors.background)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(entry) })
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(entry),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) colors.onPrimary else colors.onBackground,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
