package tech.hookin.challengor.ui.theme

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import android.view.View

/** Edge-to-edge with dark system bar icons on themes with a light page, light icons on dark ones. */
fun ComponentActivity.applySystemBars(lightPage: Boolean) {
    val style = if (lightPage) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    else SystemBarStyle.dark(Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
}

@Composable
actual fun PlatformThemeEffect(lightPage: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    LaunchedEffect(activity, lightPage) { activity.applySystemBars(lightPage) }
}

@Composable
actual fun SheetSystemBarsEffect() {
    val light = LocalThemeSpec.current.isLight
    val view = LocalView.current
    SideEffect {
        val window = generateSequence<Any>(view) { (it as? View)?.parent }
            .firstNotNullOfOrNull { (it as? DialogWindowProvider)?.window } ?: return@SideEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
