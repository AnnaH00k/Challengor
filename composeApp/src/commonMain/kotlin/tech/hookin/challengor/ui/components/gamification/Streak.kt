package tech.hookin.challengor.ui.components.gamification

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Fire as FireFilled
import com.adamglin.phosphoricons.regular.Fire
import com.adamglin.phosphoricons.regular.Snowflake
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.StreakDay
import tech.hookin.challengor.domain.StreakInfo
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.plural

/**
 * Slim pill with a flame and the current streak. Rust while today still needs doing, the primary
 * colour (sage on the dark theme) once it is done. A small snowflake shows that this week's freeze was used.
 */
@Composable
fun StreakChip(info: StreakInfo, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = when {
        info.todayDone -> colors.primary
        info.todayOpen -> ChallengorColors.Rust
        else -> colors.onSurface.copy(alpha = 0.6f)
    }
    val description = buildString {
        append("Streak: ${plural(info.current, "day")}")
        if (info.todayOpen) append(", today still open")
        if (info.freezeUsedThisWeek) append(", freeze used this week")
    }
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        shape = CircleShape,
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (info.todayDone) PhosphorIcons.Fill.FireFilled else PhosphorIcons.Regular.Fire,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = accent,
            )
            Text(info.current.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (info.freezeUsedThisWeek) {
                Icon(
                    PhosphorIcons.Regular.Snowflake,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = colors.onSurface.copy(alpha = 0.6f),
                )
            }
        }
    }
}

/**
 * Seven small dots for Monday to Sunday of the week containing [selected]: filled when done,
 * a snowflake when frozen, a rust ring for today while open, faint for missed, neutral and days
 * still ahead. The [selected] day's letter is underlined; today's is bold. Tapping a day calls [onSelect].
 */
@Composable
fun StreakWeekStrip(
    info: StreakInfo,
    modifier: Modifier = Modifier,
    selected: LocalDate = info.today,
    onSelect: ((LocalDate) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        info.weekOf(selected).forEachIndexed { index, (date, day) ->
            val isToday = date == info.today
            val isSelected = date == selected
            val tap = if (onSelect != null) Modifier.clickable { onSelect(date) } else Modifier
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = tap.semantics(mergeDescendants = true) {
                    contentDescription = buildString {
                        append("${WEEKDAY_NAMES[index]}: ${day.label}")
                        if (isToday) append(", today")
                        if (isSelected) append(", shown")
                    }
                },
            ) {
                StreakDot(day)
                Text(
                    text = WEEKDAY_LETTERS[index],
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday || isSelected) colors.onSurface else colors.onSurface.copy(alpha = 0.6f),
                    textDecoration = if (isSelected && !isToday) TextDecoration.Underline else null,
                )
            }
        }
    }
}

@Composable
private fun StreakDot(day: StreakDay?) {
    val colors = MaterialTheme.colorScheme
    val dot = Modifier.size(DOT_SIZE).clip(CircleShape)
    when (day) {
        StreakDay.DONE -> Box(dot.background(colors.primary))
        StreakDay.FROZEN -> Box(dot.border(1.dp, colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PhosphorIcons.Regular.Snowflake, contentDescription = null, modifier = Modifier.size(8.dp), tint = colors.primary)
        }
        StreakDay.OPEN -> Box(dot.border(1.5.dp, ChallengorColors.Rust, CircleShape))
        StreakDay.MISSED -> Box(dot.background(colors.outlineVariant))
        StreakDay.NEUTRAL -> Box(Modifier.size(DOT_SIZE), contentAlignment = Alignment.Center) {
            Box(Modifier.size(4.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = 0.25f)))
        }
        null -> Box(dot.border(1.dp, colors.outlineVariant, CircleShape))
    }
}

private val StreakDay?.label: String
    get() = when (this) {
        StreakDay.DONE -> "done"
        StreakDay.FROZEN -> "bridged by a freeze"
        StreakDay.MISSED -> "missed"
        StreakDay.NEUTRAL -> "nothing due"
        StreakDay.OPEN -> "still open"
        null -> "ahead"
    }

private val DOT_SIZE = 12.dp
private val WEEKDAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val WEEKDAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
