package tech.hookin.challengor.ui.theme

import androidx.compose.runtime.Composable
import tech.hookin.challengor.data.AppTheme

/** Applies [theme] outside the Compose content where the platform needs it, e.g. the system bar icons. */
@Composable
expect fun PlatformThemeEffect(theme: AppTheme)

/**
 * Put inside a bottom sheet: gives the sheet's own window the system bar icons of the app theme.
 * On Android a sheet is a separate window that otherwise follows the phone's dark mode, so the
 * dark app theme on a light phone got dark status bar icons on the dark scrim.
 */
@Composable
expect fun SheetSystemBarsEffect()
