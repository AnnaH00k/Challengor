package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.Check
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.ui.components.ColorPickerSheet
import tech.hookin.challengor.ui.components.formatHexColor
import tech.hookin.challengor.ui.theme.label
import tech.hookin.challengor.ui.theme.spec

/**
 * Theme menu in Settings: every theme with a dot of its page and card colours.
 * With "Individualised" picked, three rows below set its page, card and accent colours.
 */
@Composable
internal fun ThemeSetting(
    theme: AppTheme,
    custom: CustomThemeColors,
    onThemeChange: (AppTheme) -> Unit,
    onCustomChange: (CustomThemeColors) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Theme", style = MaterialTheme.typography.bodyLarge)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                ThemeDot(theme, custom)
                Text(theme.label, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Icon(PhosphorIcons.Regular.CaretDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AppTheme.entries.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.label) },
                        leadingIcon = { ThemeDot(entry, custom) },
                        trailingIcon = if (entry == theme) {
                            { Icon(PhosphorIcons.Regular.Check, contentDescription = "Selected", modifier = Modifier.size(18.dp)) }
                        } else null,
                        onClick = {
                            open = false
                            onThemeChange(entry)
                        },
                    )
                }
            }
        }
        if (theme == AppTheme.CUSTOM) {
            ColorRow("Page", custom.page) { onCustomChange(custom.copy(page = it)) }
            ColorRow("Cards", custom.card) { onCustomChange(custom.copy(card = it)) }
            ColorRow("Accent (buttons and highlights)", custom.accent) { onCustomChange(custom.copy(accent = it)) }
            Text(
                "Text colours are picked for you, so they stay readable.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** A dot split in two: the theme's page colour on the left, its card colour on the right. */
@Composable
private fun ThemeDot(theme: AppTheme, custom: CustomThemeColors) {
    val spec = remember(theme, custom) { theme.spec(custom) }
    val page = spec.pageColor
    val card = spec.card.surface
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(0.5f to page, 0.5f to card))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

/** One colour of the individualised theme: tap to change it with the colour picker. */
@Composable
private fun ColorRow(label: String, argb: Int, onPick: (Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        ColorPickerSheet(
            initial = Color(argb),
            onPick = { color ->
                picking = false
                onPick(color.toArgb())
            },
            onDismiss = { picking = false },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = "Change $label colour") { picking = true }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
        Text(label, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(formatHexColor(argb), style = MaterialTheme.typography.labelMedium)
    }
}
