package tech.hookin.challengor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** "3F6C9E" or "#3f6c9e" as an opaque ARGB colour; `null` unless it is exactly six hex digits. */
internal fun parseHexColor(text: String): Int? {
    val digits = text.trim().removePrefix("#")
    if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
    return (0xFF000000L or digits.toLong(16)).toInt()
}

/** An ARGB colour as "#3F6C9E" (without its alpha). */
internal fun formatHexColor(argb: Int): String =
    "#" + (argb.toLong() and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** Hue (0–360), saturation and lightness (0–1) of an ARGB colour. */
internal fun hslOf(argb: Int): Triple<Float, Float, Float> {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val high = max(r, max(g, b))
    val low = min(r, min(g, b))
    val light = (high + low) / 2
    val delta = high - low
    if (delta == 0f) return Triple(0f, 0f, light)
    val saturation = delta / (1 - abs(2 * light - 1))
    val hue = when (high) {
        r -> 60 * (((g - b) / delta).mod(6f))
        g -> 60 * ((b - r) / delta + 2)
        else -> 60 * ((r - g) / delta + 4)
    }
    return Triple(hue, saturation.coerceIn(0f, 1f), light)
}

private val HueColors = List(7) { Color.hsl(it * 60f % 360f, 1f, 0.5f) }

/**
 * Mixes a colour of one's own: a field for the shade (hue from left to right, saturation from top to
 * bottom), a lightness bar and a hex code to type, all kept in step. [onPick] gets the opaque colour.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerSheet(initial: Color, onPick: (Color) -> Unit, onDismiss: () -> Unit) {
    val start = remember { hslOf(initial.toArgb()) }
    var hue by remember { mutableFloatStateOf(start.first) }
    var saturation by remember { mutableFloatStateOf(start.second) }
    var lightness by remember { mutableFloatStateOf(start.third) }
    val color = Color.hsl(hue, saturation, lightness)
    var hexText by remember { mutableStateOf(formatHexColor(initial.toArgb())) }
    val hexValid = parseHexColor(hexText) != null

    fun fromPicker() {
        hexText = formatHexColor(Color.hsl(hue, saturation, lightness).toArgb())
    }

    // The drag areas consume their touches, so the sheet itself stays put while a colour is dragged.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Custom colour", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            // Shade: hue across, saturation down (full at the top, grey at the bottom).
            DragArea(
                modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(HueColors))
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.hsl(0f, 0f, 0.5f)))),
                onDrag = { offset, size ->
                    hue = (offset.x / size.width).coerceIn(0f, 1f) * 359.9f
                    saturation = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                    fromPicker()
                },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val center = Offset(hue / 360f * size.width, (1f - saturation) * size.height)
                    drawCircle(Color.White, radius = 11.dp.toPx(), center = center, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.4f), radius = 13.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Lightness", style = MaterialTheme.typography.labelMedium)
                DragArea(
                    modifier = Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(Color.Black, Color.hsl(hue, saturation, 0.5f), Color.White))),
                    onDrag = { offset, size ->
                        lightness = (offset.x / size.width).coerceIn(0f, 1f)
                        fromPicker()
                    },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val x = (lightness * size.width).coerceIn(14.dp.toPx(), size.width - 14.dp.toPx())
                        drawCircle(color, radius = 11.dp.toPx(), center = Offset(x, size.height / 2))
                        drawCircle(Color.White, radius = 12.dp.toPx(), center = Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(color))
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { input ->
                        hexText = input.take(7).uppercase()
                        parseHexColor(input)?.let { argb ->
                            val (h, s, l) = hslOf(argb)
                            hue = h
                            saturation = s
                            lightness = l
                        }
                    },
                    label = { Text("Hex code") },
                    placeholder = { Text("#3F6C9E") },
                    singleLine = true,
                    isError = !hexValid,
                    supportingText = if (hexValid) null else ({ Text("Six digits 0–9 or A–F, e.g. #3F6C9E") }),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = { onPick(color.copy(alpha = 1f)) }, enabled = hexValid) { Text("Use colour") }
            }
        }
    }
}

/** A box that reports where it is touched and dragged, with its size, e.g. to move a picker's handle. */
@Composable
private fun DragArea(
    modifier: Modifier,
    onDrag: (Offset, IntSize) -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                onDrag(down.position, size)
                drag(down.id) { change ->
                    change.consume()
                    onDrag(change.position, size)
                }
            }
        },
    ) { content() }
}
