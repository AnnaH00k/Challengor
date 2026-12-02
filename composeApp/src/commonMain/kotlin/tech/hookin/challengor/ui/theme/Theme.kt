package tech.hookin.challengor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.logo_challengor
import tech.hookin.challengor.resources.logo_challengor_light

/** Colours, shadows and backdrop of the picked theme; [OnCard], the shadows and the logo follow it. */
val LocalThemeSpec = staticCompositionLocalOf { AppTheme.DARK.spec() }

@Composable
fun ChallengorTheme(
    theme: AppTheme = AppTheme.DARK,
    custom: CustomThemeColors = CustomThemeColors(),
    content: @Composable () -> Unit,
) {
    val spec = remember(theme, custom) { theme.spec(custom) }
    val backdropState = remember { BackdropState() }
    CompositionLocalProvider(LocalThemeSpec provides spec, LocalBackdropState provides backdropState) {
        MaterialTheme(
            colorScheme = spec.page,
            content = content,
        )
    }
}

/**
 * Content drawn on a card: everything inside picks up the card colours of the theme
 * (e.g. sage cards on the dark theme, forest green cards on the light and underground ones).
 */
@Composable
fun OnCard(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LocalThemeSpec.current.card,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/** The "C" logo matching the current theme. */
@Composable
fun logoPainter(): Painter = painterResource(
    if (LocalThemeSpec.current.isLight) Res.drawable.logo_challengor_light else Res.drawable.logo_challengor,
)
