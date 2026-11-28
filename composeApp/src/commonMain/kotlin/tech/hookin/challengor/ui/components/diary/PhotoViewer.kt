package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.X
import kotlinx.coroutines.launch
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.screens.challenge.ConfirmDialog
import tech.hookin.challengor.ui.theme.ChallengorColors

/**
 * Full-screen view of a day's photos: swipe (or use the arrows) to move between them.
 * Pass [onDelete] to offer deleting, after a confirmation. Closes itself once [photos] is empty.
 */
@Composable
fun PhotoViewer(
    photos: List<ProgressPhoto>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onDelete: ((ProgressPhoto) -> Unit)? = null,
) {
    LaunchedEffect(photos.isEmpty()) { if (photos.isEmpty()) onDismiss() }
    if (photos.isEmpty()) return

    val pager = rememberPagerState(initialPage = initialIndex.coerceIn(0, photos.lastIndex)) { photos.size }
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<ProgressPhoto?>(null) }
    val content = ChallengorColors.Sage
    val buttonColors = IconButtonDefaults.iconButtonColors(contentColor = content)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(ChallengorColors.NearBlack)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { photos[it].id }) { page ->
                FullPhoto(photos[page])
            }

            Row(
                modifier = Modifier.fillMaxWidth().safeDrawingPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, colors = buttonColors) {
                    Icon(PhosphorIcons.Regular.X, contentDescription = "Close")
                }
                Text(
                    text = if (photos.size > 1) "${pager.currentPage + 1} / ${photos.size}" else "",
                    modifier = Modifier.weight(1f),
                    color = content,
                    style = MaterialTheme.typography.labelLarge,
                )
                if (onDelete != null) {
                    IconButton(onClick = { confirmDelete = photos.getOrNull(pager.currentPage) }, colors = buttonColors) {
                        Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete photo")
                    }
                }
            }

            if (photos.size > 1) {
                if (pager.currentPage > 0) {
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                        modifier = Modifier.align(Alignment.CenterStart).padding(8.dp),
                        colors = buttonColors,
                    ) { Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Previous photo") }
                }
                if (pager.currentPage < photos.lastIndex) {
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(8.dp),
                        colors = buttonColors,
                    ) { Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Next photo") }
                }
            }
        }

        confirmDelete?.let { photo ->
            ConfirmDialog(
                title = "Delete photo?",
                text = "It will be removed from this device. This can't be undone.",
                confirmLabel = "Delete",
                onConfirm = { confirmDelete = null; onDelete?.invoke(photo) },
                onDismiss = { confirmDelete = null },
            )
        }
    }
}

/** The full-size image, letterboxed; the preview stands in while it loads. */
@Composable
private fun FullPhoto(photo: ProgressPhoto) {
    val full by rememberPhotoBitmap(photo, thumbnail = false)
    val preview by rememberPhotoBitmap(photo, thumbnail = true)
    val bitmap = full ?: preview ?: return
    Image(
        bitmap = bitmap,
        contentDescription = "Progress photo",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
    )
}
