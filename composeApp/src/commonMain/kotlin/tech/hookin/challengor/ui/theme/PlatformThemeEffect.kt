package tech.hookin.challengor.ui.theme

import androidx.compose.runtime.Composable
/**
 * Applies the theme outside the Compose content where the platform needs it, e.g. the system bar icons.
 * [lightPage]: the theme has a light page, so the system needs dark icons and the light app icon.
 */
@Composable
expect fun PlatformThemeEffect(lightPage: Boolean)

/**
 * Put inside a bottom sheet: gives the sheet's own window the system bar icons of the app theme.
 * On Android a sheet is a separate window that otherwise follows the phone's dark mode, so the
 * dark app theme on a light phone got dark status bar icons on the dark scrim.
 */
@Composable
expect fun SheetSystemBarsEffect()
