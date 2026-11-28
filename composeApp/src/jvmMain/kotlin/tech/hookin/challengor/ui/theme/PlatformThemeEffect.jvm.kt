package tech.hookin.challengor.ui.theme

import androidx.compose.runtime.Composable
import tech.hookin.challengor.data.AppTheme

@Composable
actual fun PlatformThemeEffect(theme: AppTheme) {
    // Nothing to adjust outside the app's own content on this platform.
}

@Composable
actual fun SheetSystemBarsEffect() {
    // Sheets are drawn in the app's own window here.
}
