package tech.hookin.challengor.ui.components.diary

import androidx.compose.runtime.Composable

/** No photos on the web. */
@Composable
internal actual fun rememberCameraLauncher(onPhoto: (ByteArray?) -> Unit): (() -> Unit)? = null
