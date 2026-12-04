package tech.hookin.challengor

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.seedDemo
import tech.hookin.challengor.ui.components.AdMode
import tech.hookin.challengor.ui.components.AdsConfig
import tech.hookin.challengor.ui.utils.challengeIdFromFragment

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // Set before the container reads its settings (see provideSettings).
    WebDemo.enabled = WebDemo.isDemoQuery(window.location.search)
    // The demo runs inside the landing page, which stays ad-free.
    if (WebDemo.enabled) AdsConfig.mode = AdMode.OFF
    // Shared links look like https://…/Challengor/#/challenge/<id>
    val sharedChallengeId = challengeIdFromFragment(window.location.hash)
    if (WebDemo.enabled) {
        // Charlotte's data goes in before the first screen, so the app opens on Today.
        MainScope().launch {
            val container = AppContainer.awaitShared()
            container.seedDemo()
            ComposeViewport { App(initialChallengeId = sharedChallengeId, container = container) }
        }
    } else {
        ComposeViewport {
            App(initialChallengeId = sharedChallengeId)
        }
    }
}
