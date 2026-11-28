package tech.hookin.challengor.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Fire
import tech.hookin.challengor.domain.SpreadStats
import tech.hookin.challengor.ui.utils.formatUnitAmount
import tech.hookin.challengor.ui.utils.plural

/** A butter knife spreading a smear of butter: for goals reached by spreading missed work over other days. */
val ButterKnife: ImageVector by lazy {
    fun ImageVector.Builder.stroke(path: String) = addPath(
        pathData = addPathNodes(path),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    ImageVector.Builder(name = "ButterKnife", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            // Handle, tilted up to the right.
            stroke("M17.5,2.5 L21,6 L16.5,10.5 L13,7 Z")
            // Blade with a rounded tip, resting on the butter.
            stroke("M13,7 L16.5,10.5 L9.5,17.5 C8.5,18.5 6.8,18.6 6,17.8 L5.7,17.5 C4.9,16.7 5,15 6,14 Z")
            // The smear.
            stroke("M2.5,21 C4.5,19.8 6,22 8,20.9 S11.5,19.8 13.5,20.9")
        }
        .build()
}

/**
 * Shows how a challenge was done: "Consistent" when every day was done on the day itself,
 * a butter knife with "Spread ×N" when missed work was made up on other days. Nothing otherwise.
 */
@Composable
fun SpreadBadge(stats: SpreadStats, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (icon, text) = when {
        stats.hasSpread -> ButterKnife to "Spread ×${stats.spreadDays}"
        stats.isConsistent -> PhosphorIcons.Regular.Fire to "Consistent"
        else -> return
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (stats.isConsistent) colors.primary else colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.primary)
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Overview of on-time, spread and missed days, streaks and how much was spread. */
@Composable
fun ConsistencyOverview(stats: SpreadStats, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Consistency", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            SpreadBadge(stats)
        }
        if (stats.countedDays == 0) {
            Text("Nothing to look back on yet.", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(
            "${stats.onTimeDays} of ${plural(stats.countedDays, "day")} on time · ${stats.spreadDays} spread · " +
                "${stats.partlyDoneDays} partly done · ${stats.missedDays} missed",
            style = MaterialTheme.typography.bodyMedium,
        )
        // One thin bar in three parts. Missed days stay neutral: not reaching everything is okay.
        Row(
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.outlineVariant),
        ) {
            listOf(
                stats.onTimeDays to colors.primary,
                stats.spreadDays to colors.tertiary,
                stats.partlyDoneDays to colors.secondary,
            ).forEach { (count, color) ->
                if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color))
            }
            if (stats.missedDays > 0) Box(Modifier.weight(stats.missedDays.toFloat()).fillMaxHeight())
        }
        Text(
            "Longest streak: ${plural(stats.longestOnTimeStreak, "day")} · current: ${stats.currentOnTimeStreak}",
            style = MaterialTheme.typography.bodySmall,
        )
        val spreadParts = stats.amountSpread.map { (unit, amount) -> formatUnitAmount(amount, unit) }
        if (spreadParts.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(ButterKnife, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.tertiary)
                Text("Made up later: " + spreadParts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
