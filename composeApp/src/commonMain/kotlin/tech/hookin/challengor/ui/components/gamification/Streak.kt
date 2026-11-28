package tech.hookin.challengor.ui.components.gamification

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import tech.hookin.challengor.model.MAX_STREAK_FREEZES
import tech.hookin.challengor.ui.components.rewardedAdsAvailable
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect
import tech.hookin.challengor.ui.utils.plural

/**
 * Slim pill with a flame and the current streak. Rust while today still needs doing, the primary
 * colour (sage on the dark theme) once it is done. A small snowflake shows that a freeze bridged a day
 * this week. With [onClick] the chip opens more, e.g. the [StreakSheet].
 */
@Composable
fun StreakChip(info: StreakInfo, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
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
    val tap = if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier
    Surface(
        modifier = modifier.then(tap).semantics(mergeDescendants = true) { contentDescription = description },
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

/**
 * The streak with its week, best run and freezes, as a bottom sheet. [onEarnFreeze] gets another
 * freeze (behind a rewarded ad); its button is hidden once [MAX_STREAK_FREEZES] are held.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreakSheet(info: StreakInfo, onEarnFreeze: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${plural(info.current, "day")} streak", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Best: ${plural(info.longest, "day")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
            StreakWeekStrip(info)
            StreakFreezes(info, onEarnFreeze)
        }
    }
}

/**
 * "1/2 freezes" with what a freeze does and, below the cap, a button to earn one. Without rewarded
 * ads (ad-free, or no ads on this platform) the button gives the freeze right away.
 */
@Composable
fun StreakFreezes(info: StreakInfo, onEarnFreeze: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = "${info.freezesAvailable} of $MAX_STREAK_FREEZES streak freezes"
            },
        ) {
            Icon(PhosphorIcons.Regular.Snowflake, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.primary)
            Text(
                "${info.freezesAvailable}/$MAX_STREAK_FREEZES freezes",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            "A freeze saves your streak on a day you miss. You can hold $MAX_STREAK_FREEZES at a time.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface.copy(alpha = 0.7f),
        )
        if (info.canEarnFreeze) {
            OutlinedButton(onClick = onEarnFreeze) {
                Text(if (rewardedAdsAvailable) "Watch an ad for a freeze" else "Get a freeze")
            }
        }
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
