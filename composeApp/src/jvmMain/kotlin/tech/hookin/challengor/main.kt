package tech.hookin.challengor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.vinceglb.filekit.FileKit
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.StartupTiming
import tech.hookin.challengor.data.isLightPage
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.logo_challengor
import tech.hookin.challengor.resources.logo_challengor_light

fun main() {
    StartupTiming.begin { println(it) }
    // Gives photos a per-app files folder on desktop.
    FileKit.init(appId = "tech.hookin.challengor")
    // Reading all stored data takes a while with a lot of it: do it in the background, the window opens at once.
    AppContainer.startLoading()
    runApp()
}

private fun runApp() = application {
    val container by produceState(AppContainer.loaded) {
        if (value == null) value = AppContainer.awaitShared()
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Challengor",
        icon = windowIcon(container),
    ) {
        App(container = container)
    }
}

/** The window / taskbar icon follows the chosen theme; the default one until the data is loaded. */
@Composable
private fun windowIcon(container: AppContainer?): Painter {
    val lightPage = if (container == null) {
        false
    } else {
        val theme by container.preferences.theme.collectAsState()
        val customTheme by container.preferences.customTheme.collectAsState()
        isLightPage(theme, customTheme)
    }
    return painterResource(if (lightPage) Res.drawable.logo_challengor_light else Res.drawable.logo_challengor)
}
