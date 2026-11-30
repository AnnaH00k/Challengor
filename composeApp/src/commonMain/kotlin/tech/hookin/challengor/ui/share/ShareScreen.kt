package tech.hookin.challengor.ui.share

import androidx.compose.foundation.layout.Arrangement
import tech.hookin.challengor.ui.utils.isWebPlatform
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.MainButton
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.utils.encodeToPng
import tech.hookin.challengor.ui.utils.rememberImageSharer

/**
 * Preview of the share image of a day or of the whole journey so far, with a format
 * (Story / Square) and colour choice, and a button
 * that hands the full-size PNG to the share sheet (save dialog on desktop, download on the web).
 */
@Composable
fun ShareScreen(viewModel: ShareViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val layer = rememberGraphicsLayer()
    val shareImage = rememberImageSharer()
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { BackTopBar(title = "Share", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val fileName = state.fileName
        if (fileName == null) {
            Box(Modifier.padding(padding)) { EmptyState("This challenge can't be shared any more.") }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ScopeChoice(state, viewModel)
            Choices(state, viewModel)
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                CardPreview(state, layer, maxWidthPx = constraints.maxWidth, maxHeightPx = constraints.maxHeight)
            }
            MainButton(
                text = if (exporting) "Preparing…" else if (isWebPlatform) "Download image" else "Share",
                enabled = state.canShare && !exporting,
                modifier = Modifier.widthIn(min = 200.dp),
                onClick = {
                    exporting = true
                    scope.launch {
                        runCatching {
                            val bitmap = layer.toImageBitmap()
                            withContext(Dispatchers.Default) { bitmap.encodeToPng() }
                        }
                            .onSuccess { shareImage(fileName, it) }
                        exporting = false
                    }
                },
            )
        }
    }
}

/** "This day" or "Whole journey". */
@Composable
private fun ScopeChoice(state: ShareUiState, viewModel: ShareViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        ShareScope.entries.forEach { scope ->
            FilterChip(
                selected = state.scope == scope,
                onClick = { viewModel.setScope(scope) },
                label = { Text(scope.label) },
                colors = chipColors(),
            )
        }
    }
}

@Composable
private fun Choices(state: ShareUiState, viewModel: ShareViewModel) {
    // Wraps to a second line on narrow phones.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        ShareFormat.entries.forEach { format ->
            FilterChip(
                selected = state.format == format,
                onClick = { viewModel.setFormat(format) },
                label = { Text(format.label) },
                colors = chipColors(),
            )
        }
        Spacer(Modifier.width(8.dp))
        ShareCardStyle.entries.forEach { style ->
            FilterChip(
                selected = state.style == style,
                onClick = { viewModel.setStyle(style) },
                label = { Text(style.label) },
                colors = chipColors(),
            )
        }
    }
}

/** The card at full pixel size, shrunk to fit the available space and recorded into [layer]. */
@Composable
private fun CardPreview(state: ShareUiState, layer: GraphicsLayer, maxWidthPx: Int, maxHeightPx: Int) {
    val format = state.format
    val scale = minOf(maxWidthPx.toFloat() / format.widthPx, maxHeightPx.toFloat() / format.heightPx)
        .coerceAtMost(1f)
    // Rounded and lifted on screen only; the exported image keeps square corners.
    val shape = RoundedCornerShape(16.dp)
    CapturedAtFullSize(
        widthPx = format.widthPx,
        heightPx = format.heightPx,
        scale = scale,
        layer = layer,
        modifier = Modifier.shadow(12.dp, shape).clip(shape),
    ) {
        val journey = state.journey
        val day = state.data
        when {
            state.scope == ShareScope.JOURNEY && journey != null ->
                JourneyCard(data = journey, format = format, style = state.style, photos = state.photos)
            day != null -> ShareCard(data = day, format = format, style = state.style, photos = state.photos)
        }
    }
}
