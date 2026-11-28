package tech.hookin.challengor.ui.components.diary

import androidx.compose.runtime.Composable

/** Desktop has no camera picker: photos come from files. */
@Composable
internal actual fun rememberCameraLauncher(onPhoto: (ByteArray?) -> Unit): (() -> Unit)? = null
