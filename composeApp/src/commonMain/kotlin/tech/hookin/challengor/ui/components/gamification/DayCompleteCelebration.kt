package tech.hookin.challengor.ui.components.gamification

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.SealCheck
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.randomTreat
import tech.hookin.challengor.ui.theme.ChallengorColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute

/**
 * Shown whenever every task of a day gets done: a burst of confetti and a little reward,
 * a random treat the user can reshuffle.
 */
@Composable
fun DayCompleteCelebration(isToday: Boolean, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scale = remember { Animatable(0.6f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(durationMillis = 280)) }
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    var treat by remember { mutableStateOf(randomTreat()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Confetti(modifier = Modifier.fillMaxSize())
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surface,
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        this.alpha = alpha.value
                        scaleX = scale.value
                        scaleY = scale.value
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(PhosphorIcons.Regular.SealCheck, contentDescription = null, tint = colors.primary, modifier = Modifier.size(64.dp))
                    Text(
                        if (isToday) "Day complete!" else "All done for that day!",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        if (isToday) "You've finished every task – the rest of the day is yours. How about this:"
                        else "Every task is ticked off. Reward yourself:",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AnimatedContent(
                            targetState = treat,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
                            label = "treat",
                        ) { text ->
                            Text(
                                text,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                    TextButton(onClick = { treat = randomTreat(except = treat) }) { Text("Another idea") }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    ) {
                        Text("Thanks!")
                    }
                }
            }
        }
    }
}

private class ConfettiPiece(
    val angle: Float,
    val speed: Float,
    val spin: Float,
    val size: Float,
    val color: Color,
    val round: Boolean,
    val delay: Float,
)

private val ConfettiColors = listOf(
    ChallengorColors.Sage,
    ChallengorColors.Rust,
    ChallengorColors.White,
    ChallengorColors.ForestLighter,
    Color(0xFFE0B04A),
)

private const val ConfettiSeconds = 2.8f
private const val DemoConfettiSeconds = 0.55f
private const val Gravity = 900f

/** Two bursts of confetti from the top that tumble down and fade out. */
@Composable
private fun Confetti(modifier: Modifier = Modifier) {
    val pieces = remember {
        List(90) {
            ConfettiPiece(
                // Mostly upwards, fanned out to both sides.
                angle = (-PI / 2 + (Random.nextFloat() - 0.5f) * PI * 0.9f).toFloat(),
                speed = 450f + Random.nextFloat() * 650f,
                spin = (Random.nextFloat() - 0.5f) * 900f,
                size = 6f + Random.nextFloat() * 10f,
                color = ConfettiColors.random(),
                round = Random.nextBoolean(),
                delay = if (it % 3 == 0) 0.35f else 0f,
            )
        }
    }
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        // The debug screenshot keeps the confetti in mid-air.
        if (DemoLaunch.route == ScreenshotRoute.DONE) {
            elapsed = DemoConfettiSeconds
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (elapsed < ConfettiSeconds + 0.4f) {
            withFrameNanos { elapsed = (it - start) / 1_000_000_000f }
        }
    }
    Canvas(modifier = modifier) {
        val origin = Offset(size.width / 2f, size.height * 0.3f)
        pieces.forEach { piece ->
            val t = elapsed - piece.delay
            if (t <= 0f) return@forEach
            val fade = (1f - t / ConfettiSeconds).coerceIn(0f, 1f)
            if (fade == 0f) return@forEach
            val x = origin.x + cos(piece.angle) * piece.speed * t
            val y = origin.y + sin(piece.angle) * piece.speed * t + Gravity * t * t / 2f
            val color = piece.color.copy(alpha = fade)
            // Sizes are in dp, so the pieces are as big on dense screens.
            val pieceSize = piece.size * density
            if (piece.round) {
                drawCircle(color, radius = pieceSize / 2f, center = Offset(x, y))
            } else {
                rotate(piece.spin * t, pivot = Offset(x, y)) {
                    drawRect(
                        color,
                        topLeft = Offset(x - pieceSize / 2f, y - pieceSize / 4f),
                        size = Size(pieceSize, pieceSize / 2f),
                    )
                }
            }
        }
    }
}
