package tech.hookin.challengor.ui.components.gamification

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Camera
import com.adamglin.phosphoricons.regular.Fire
import com.adamglin.phosphoricons.regular.FlagCheckered
import com.adamglin.phosphoricons.regular.Footprints
import com.adamglin.phosphoricons.regular.Notebook
import com.adamglin.phosphoricons.regular.PencilSimpleLine
import com.adamglin.phosphoricons.regular.SealCheck
import kotlinx.coroutines.launch
import tech.hookin.challengor.domain.Badge
import tech.hookin.challengor.domain.BadgeMetric
import tech.hookin.challengor.domain.BadgeStatus

/** Monochrome line icon of a badge; all tiers of one metric share it. */
val Badge.icon: ImageVector
    get() = when (metric) {
        BadgeMetric.JOINED -> PhosphorIcons.Regular.Footprints
        BadgeMetric.COMPLETED -> PhosphorIcons.Regular.FlagCheckered
        BadgeMetric.FLAWLESS -> PhosphorIcons.Regular.SealCheck
        BadgeMetric.LONGEST_STREAK -> PhosphorIcons.Regular.Fire
        BadgeMetric.NOTES -> PhosphorIcons.Regular.Notebook
        BadgeMetric.PHOTOS -> PhosphorIcons.Regular.Camera
        BadgeMetric.CREATED -> PhosphorIcons.Regular.PencilSimpleLine
    }

/**
 * Round medallion with the badge's line icon. Earned: filled with the primary colour (forest on light,
 * sage on dark). Locked: outlined and muted, with a thin ring showing the way there. Tiers above the
 * first show as small pips under the icon.
 */
@Composable
fun BadgeMedallion(status: BadgeStatus, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val colors = MaterialTheme.colorScheme
    val badge = status.badge
    val description = if (status.earned) {
        "${badge.title}, earned"
    } else {
        "${badge.title}, ${minOf(status.count, badge.threshold)} of ${badge.threshold}"
    }
    val content = if (status.earned) colors.onPrimary else colors.onSurface.copy(alpha = 0.45f)
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description }
            .then(
                if (status.earned) {
                    Modifier.background(colors.primary, CircleShape)
                } else {
                    Modifier.border(1.dp, colors.outlineVariant, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!status.earned && status.progress > 0f) {
            CircularProgressIndicator(
                progress = { status.progress },
                modifier = Modifier.size(size),
                color = colors.primary,
                trackColor = colors.outlineVariant.copy(alpha = 0f),
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
            )
        }
        Icon(badge.icon, contentDescription = null, modifier = Modifier.size(size * 0.44f), tint = content)
        if (badge.tierCount > 1 && badge.tier > 1) {
            TierPips(
                tier = badge.tier,
                color = content,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.12f),
            )
        }
    }
}

@Composable
private fun TierPips(tier: Int, color: Color, modifier: Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(tier) { Box(Modifier.size(3.dp).background(color, CircleShape)) }
    }
}

/**
 * All badges as a wrapping grid of medallions, each with its title underneath.
 * [onBadgeClick] makes them tappable, e.g. to show the description.
 */
@Composable
fun BadgeShelf(
    statuses: List<BadgeStatus>,
    modifier: Modifier = Modifier,
    medallionSize: Dp = 56.dp,
    onBadgeClick: ((BadgeStatus) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        statuses.forEach { status ->
            Column(
                modifier = Modifier
                    .width(medallionSize + 20.dp)
                    .then(if (onBadgeClick != null) Modifier.clickable { onBadgeClick(status) } else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BadgeMedallion(status, size = medallionSize)
                Text(
                    text = status.badge.title,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (status.earned) colors.onSurface else colors.onSurface.copy(alpha = 0.6f),
                )
            }
        }
    }
}

/**
 * Celebrates a freshly earned badge: the medallion scales in with a soft fade, then title,
 * description and a "Nice" button that calls [onDismiss]. Mark the badge as seen in [onDismiss].
 */
@Composable
fun BadgeCelebration(badge: Badge, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scale = remember(badge) { Animatable(0.6f) }
    val alpha = remember(badge) { Animatable(0f) }
    LaunchedEffect(badge) {
        launch { alpha.animateTo(1f, tween(durationMillis = 280)) }
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surface,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.graphicsLayer { this.alpha = alpha.value },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Badge earned",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface.copy(alpha = 0.7f),
                )
                BadgeMedallion(
                    status = BadgeStatus(badge, count = badge.threshold),
                    size = 96.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                )
                Text(badge.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(badge.description, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                ) {
                    Text("Nice")
                }
            }
        }
    }
}
