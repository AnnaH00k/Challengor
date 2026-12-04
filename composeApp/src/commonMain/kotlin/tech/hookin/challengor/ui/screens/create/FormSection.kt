package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.keepsFocusOnTap

/** Background of a [FormSection], so neighbouring steps of the form don't look alike. */
internal enum class SectionTone { PLAIN, LOW, ACCENT }

/** One step of the form: a raised box with a numbered header and its own [tone]. */
@Composable
internal fun FormSection(
    number: Int?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tone: SectionTone = SectionTone.PLAIN,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val (container, onContainer) = when (tone) {
        SectionTone.PLAIN -> colors.surface to colors.onSurface
        SectionTone.LOW -> colors.surfaceContainerLow to colors.onSurface
        SectionTone.ACCENT -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    Surface(
        modifier = modifier.fillMaxWidth().neumorphic(shape),
        shape = shape,
        color = container,
        contentColor = onContainer,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(number, title, subtitle)
            content()
        }
    }
}

/** A step's number and title, also used on its own where the step's parts are boxes themselves. */
@Composable
internal fun SectionHeader(number: Int?, title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (number != null) NumberBadge(number)
        Column(modifier = Modifier.padding(start = if (number != null) 12.dp else 0.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun NumberBadge(number: Int, size: Dp = 28.dp, outlined: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = if (outlined) colors.surface else colors.primary,
        contentColor = if (outlined) colors.primary else colors.onPrimary,
        border = if (outlined) BorderStroke(1.dp, colors.primary) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** One choice out of a few [options] as a segmented row, e.g. checkbox · amount · time. */
@Composable
internal fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (T) -> Boolean = { true },
    icon: ((T) -> ImageVector)? = null,
) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                enabled = enabled(option),
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = { icon?.let { Icon(it(option), contentDescription = null, modifier = Modifier.size(18.dp)) } },
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.surface,
                    inactiveContentColor = colors.onSurface,
                ),
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth().keepsFocusOnTap(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}
