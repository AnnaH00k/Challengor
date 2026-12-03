package tech.hookin.challengor.ui.screens.intro

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Fire
import com.adamglin.phosphoricons.fill.Heart
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.ShareNetwork
import com.adamglin.phosphoricons.regular.Snowflake
import com.adamglin.phosphoricons.regular.UsersThree

// Small looping drawings for the intro pages, built from plain shapes and icons.

/** A rounded card in the app's card colours. */
@Composable
private fun MiniCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .padding(12.dp),
    ) { content() }
}

/** Three tasks that tick one after another, next to a growing streak with two freezes. */
@Composable
internal fun ChallengeIllustration() {
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "tasks")
    val step by loop.animateFloat(
        initialValue = 0f,
        targetValue = 4.5f,
        animationSpec = infiniteRepeatable(tween(4500, easing = LinearEasing), RepeatMode.Restart),
        label = "step",
    )
    val ticked = step.toInt().coerceAtMost(3)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniCard(Modifier.width(190.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("10 push-ups", "Run 5 km", "Read 20 min").forEachIndexed { i, label ->
                    val done = i < ticked
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .background(if (done) colors.primary else colors.surface, RoundedCornerShape(6.dp))
                                .border(2.dp, colors.primary, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (done) Icon(PhosphorIcons.Regular.Check, null, tint = colors.onPrimary, modifier = Modifier.size(16.dp))
                        }
                        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val flame = 1f + 0.08f * (step - step.toInt())
            Icon(
                PhosphorIcons.Fill.Fire,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(44.dp).graphicsLayer { scaleX = flame; scaleY = flame },
            )
            Text("${11 + ticked} days", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.onBackground)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(2) { Icon(PhosphorIcons.Regular.Snowflake, null, tint = colors.onBackground, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

/** A small calendar with an event being dragged, next to a running timer. */
@Composable
internal fun CalendarIllustration() {
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "calendar")
    val drag by loop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drag",
    )
    val seconds by loop.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart),
        label = "seconds",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(PhosphorIcons.Regular.CalendarBlank, null, tint = colors.onSurface, modifier = Modifier.size(18.dp))
                    Text("This week", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                }
                Box {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(5) {
                                    Box(Modifier.size(18.dp).background(colors.onSurface.copy(alpha = 0.12f), RoundedCornerShape(4.dp)))
                                }
                            }
                        }
                    }
                    // The event moves two days to the right and one row down, then back.
                    Box(
                        Modifier
                            .offset(x = (22 * 2 * drag).dp + 22.dp, y = (22 * drag).dp)
                            .size(width = 40.dp, height = 18.dp)
                            .background(colors.primary, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            val track = colors.onBackground.copy(alpha = 0.15f)
            val accent = colors.primary
            Canvas(Modifier.size(96.dp)) {
                val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                drawArc(track, 0f, 360f, useCenter = false, style = stroke)
                drawArc(accent, -90f, 360f * (seconds / 60f), useCenter = false, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(PhosphorIcons.Regular.Play, null, tint = colors.onBackground, modifier = Modifier.size(18.dp))
                Text(
                    "1:24:" + seconds.toInt().toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onBackground,
                )
            }
        }
    }
}

/** A share card that floats up and down, with share and link badges. */
@Composable
internal fun ShareIllustration() {
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "share")
    val float by loop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float",
    )
    Box(contentAlignment = Alignment.Center) {
        MiniCard(
            Modifier
                .width(170.dp)
                .graphicsLayer {
                    translationY = -10.dp.toPx() * float
                    rotationZ = -4f + 4f * float
                },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Day 12", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface)
                Box(Modifier.fillMaxWidth().height(8.dp).background(colors.onSurface.copy(alpha = 0.15f), CircleShape)) {
                    Box(Modifier.fillMaxWidth(0.75f).height(8.dp).background(colors.primary, CircleShape))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(PhosphorIcons.Fill.Fire, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text("3 of 4 tasks", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                }
            }
        }
        Badge(Modifier.offset(x = 95.dp, y = (-40).dp).graphicsLayer { scaleX = 0.9f + 0.2f * float; scaleY = 0.9f + 0.2f * float }) {
            Icon(PhosphorIcons.Regular.ShareNetwork, "Share", tint = colors.onPrimary, modifier = Modifier.size(20.dp))
        }
        Badge(Modifier.offset(x = (-95).dp, y = 40.dp).graphicsLayer { scaleX = 1.1f - 0.2f * float; scaleY = 1.1f - 0.2f * float }) {
            Icon(PhosphorIcons.Regular.LinkSimple, "Link", tint = colors.onPrimary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Badge(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.size(40.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        content()
    }
}

/** A beating heart above a small server rack with blinking lights and friends next to it. */
@Composable
internal fun SupportIllustration() {
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "support")
    val beat by loop.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "beat",
    )
    val blink by loop.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "blink",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                PhosphorIcons.Fill.Heart,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(48.dp).graphicsLayer { scaleX = beat; scaleY = beat },
            )
            // The server: three units, one light on at a time.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    Row(
                        Modifier
                            .size(width = 96.dp, height = 22.dp)
                            .background(colors.surface, RoundedCornerShape(5.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val on = blink.toInt() == i
                        Box(Modifier.size(8.dp).background(if (on) colors.primary else colors.onSurface.copy(alpha = 0.2f), CircleShape))
                        Box(Modifier.fillMaxWidth().height(4.dp).background(colors.onSurface.copy(alpha = 0.2f), CircleShape))
                    }
                }
            }
        }
        Icon(PhosphorIcons.Regular.UsersThree, contentDescription = null, tint = colors.onBackground, modifier = Modifier.size(56.dp))
    }
}
