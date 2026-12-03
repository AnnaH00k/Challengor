package tech.hookin.challengor.ui.screens.challenge

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.ui.components.AdMode
import tech.hookin.challengor.ui.components.AdsConfig
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class JoinChallengeTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        AdsConfig.mode = AdMode.PLACEHOLDER
    }

    @AfterTest
    fun tearDown() {
        AdsConfig.mode = AdsConfig.defaultMode
        Dispatchers.resetMain()
    }

    @Test
    fun joiningASampleChallengeNeedsNoVideoAdEvenWithAdsOn() {
        val app = AppContainer(MapSettings(), FakeClock(), seedSamples = true)
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val viewModel = ChallengeDetailViewModel(app, "sample-outdoorsy", me.id)
        assertTrue(viewModel.uiState.value.canJoin)

        viewModel.join()

        assertNotNull(app.store.current.activeParticipation("sample-outdoorsy", me.id), "joined right away")
    }
}
