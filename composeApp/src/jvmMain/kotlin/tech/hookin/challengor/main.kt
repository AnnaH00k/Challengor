package tech.hookin.challengor

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.vinceglb.filekit.FileKit
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.isLightPage
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.logo_challengor
import tech.hookin.challengor.resources.logo_challengor_light

fun main() {
    // Gives photos a per-app files folder on desktop.
    FileKit.init(appId = "tech.hookin.challengor")
    runApp()
}

private fun runApp() = application {
    val container = AppContainer.shared
    val theme by container.preferences.theme.collectAsState()
    val customTheme by container.preferences.customTheme.collectAsState()
    Window(
        onCloseRequest = ::exitApplication,
        title = "Challengor",
        // The window / taskbar icon follows the chosen theme.
        icon = painterResource(if (isLightPage(theme, customTheme)) Res.drawable.logo_challengor_light else Res.drawable.logo_challengor),
    ) {
        App(container = container)
    }
}
