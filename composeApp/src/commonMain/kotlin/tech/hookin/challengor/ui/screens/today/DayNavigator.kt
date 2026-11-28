package tech.hookin.challengor.ui.screens.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort

private const val DateLabelMillis = 250

/** Selected day with arrows to step one day, shown centered in the dashboard's top bar. */
@Composable
fun DayNavigator(state: TodayUiState, onShiftDays: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShiftDays(-1) }, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Previous day")
        }
        // The date slides in the same direction as the page below it.
        AnimatedContent(
            targetState = state.selectedDate,
            transitionSpec = {
                val sign = if (targetState > initialState) 1 else -1
                val slide = tween<IntOffset>(DateLabelMillis, easing = FastOutSlowInEasing)
                val fade = tween<Float>(DateLabelMillis, easing = FastOutSlowInEasing)
                ContentTransform(
                    targetContentEnter = slideInHorizontally(slide) { sign * it / 2 } + fadeIn(fade),
                    initialContentExit = slideOutHorizontally(slide) { -sign * it / 2 } + fadeOut(fade),
                    sizeTransform = SizeTransform(clip = false),
                )
            },
            contentAlignment = Alignment.Center,
            label = "date",
        ) { date ->
            Text(
                text = "${date.weekdayShort()}, ${date.short()}",
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        IconButton(onClick = { onShiftDays(1) }, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Next day")
        }
    }
}
