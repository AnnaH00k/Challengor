package tech.hookin.challengor

import tech.hookin.challengor.ui.navigation.DashboardRoute
import tech.hookin.challengor.ui.navigation.IntroRoute
import tech.hookin.challengor.ui.navigation.WelcomeRoute
import kotlin.test.Test
import kotlin.test.assertEquals

class StartRouteTest {
    @Test
    fun freshDeviceShowsTheIntro() {
        assertEquals(IntroRoute(), startRoute(hasUser = false, tutorialSeen = false))
    }

    @Test
    fun introSeenWithoutProfileAsksForAName() {
        assertEquals(WelcomeRoute, startRoute(hasUser = false, tutorialSeen = true))
    }

    @Test
    fun profileOpensTheDashboard() {
        assertEquals(DashboardRoute, startRoute(hasUser = true, tutorialSeen = true))
        assertEquals(DashboardRoute, startRoute(hasUser = true, tutorialSeen = false))
    }
}
