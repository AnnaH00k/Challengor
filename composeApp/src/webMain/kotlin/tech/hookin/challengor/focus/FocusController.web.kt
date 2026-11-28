package tech.hookin.challengor.focus

import androidx.compose.runtime.Composable

/** Browsers can't silence the device or keep the user on the page. */
@Composable
actual fun rememberFocusController(): FocusController = NoFocusController
