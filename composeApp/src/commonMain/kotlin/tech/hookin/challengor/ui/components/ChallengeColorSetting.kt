package tech.hookin.challengor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import tech.hookin.challengor.ui.theme.ChallengePalette
import tech.hookin.challengor.ui.theme.challengeColor

private val RainbowColors = List(7) { Color.hsl(it * 60f % 360f, 0.75f, 0.55f) }

private val ColorNames = listOf(
    "Rust", "Ocean", "Teal", "Mustard", "Plum", "Coral", "Sky", "Moss", "Berry", "Slate", "Amber", "Lavender",
)

/**
 * The challenge's colour in the time statistics, the tracker and the calendar: "Auto", one of the
 * palette's colours or a custom one (hex code or picker, a negative value, see [challengeColor]).
 * [picked] is the user's own choice (`null` = automatic), [current] the colour shown now.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChallengeColorSetting(
    picked: Int?,
    current: Int,
    onPick: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mixing by remember { mutableStateOf(false) }
    if (mixing) {
        ColorPickerSheet(
            initial = challengeColor(picked ?: current),
            onPick = { color ->
                mixing = false
                onPick(color.toArgb())
            },
            onDismiss = { mixing = false },
        )
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Colour", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Used for this challenge in the time statistics, the tracker and the calendar.",
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Swatch(
                color = challengeColor(current),
                selected = picked == null,
                label = "Auto",
                onClick = { onPick(null) },
                showAuto = true,
            )
            ChallengePalette.indices.forEach { index ->
                Swatch(
                    color = ChallengePalette[index],
                    selected = picked == index,
                    label = ColorNames.getOrElse(index) { "Colour ${index + 1}" },
                    onClick = { onPick(index) },
                )
            }
            val custom = picked?.takeIf { it < 0 }
            Swatch(
                color = custom?.let(::challengeColor),
                selected = custom != null,
                label = custom?.let { "Custom colour ${formatHexColor(it)}" } ?: "Custom colour",
                onClick = { mixing = true },
            )
        }
    }
}

/** A round colour to tap; without a [color] it is the rainbow "+" that opens the colour picker. */
@Composable
private fun Swatch(color: Color?, selected: Boolean, label: String, onClick: () -> Unit, showAuto: Boolean = false) {
    val ring = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(36.dp)
            .then(if (selected) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .then(if (color != null) Modifier.background(color) else Modifier.background(Brush.sweepGradient(RainbowColors)))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            color == null -> Text("+", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            showAuto -> Text("A", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            selected -> Icon(PhosphorIcons.Regular.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

/** [ChallengeColorSetting] in a bottom sheet, e.g. from a colour dot in the statistics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengeColorSheet(
    title: String,
    picked: Int?,
    current: Int,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ChallengeColorSetting(
                picked = picked,
                current = current,
                onPick = { onPick(it); onDismiss() },
            )
        }
    }
}
