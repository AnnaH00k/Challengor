package tech.hookin.challengor.focus

import androidx.compose.runtime.Composable

/** The desktop app has no Do Not Disturb or screen pinning to switch. */
@Composable
actual fun rememberFocusController(): FocusController = NoFocusController
