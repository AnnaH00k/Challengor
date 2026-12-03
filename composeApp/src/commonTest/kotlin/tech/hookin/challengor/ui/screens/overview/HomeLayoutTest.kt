package tech.hookin.challengor.ui.screens.overview

import tech.hookin.challengor.data.MainView
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeLayoutTest {
    @Test
    fun dashboardOnWideDesktopWindow() {
        assertEquals(HomeLayout.OVERVIEW, resolveHomeLayout(MainView.DASHBOARD, isDesktopOrWeb = true, widthDp = 1440f))
    }

    @Test
    fun dashboardFromExactlyTheMinimumWidth() {
        assertEquals(HomeLayout.OVERVIEW, resolveHomeLayout(MainView.DASHBOARD, isDesktopOrWeb = true, widthDp = 1000f))
        assertEquals(HomeLayout.TABS, resolveHomeLayout(MainView.DASHBOARD, isDesktopOrWeb = true, widthDp = 999.5f))
    }

    @Test
    fun tabsWhenNotChosen() {
        assertEquals(HomeLayout.TABS, resolveHomeLayout(MainView.TABS, isDesktopOrWeb = true, widthDp = 1600f))
    }

    @Test
    fun tabsOnPhonesAndTabletsEvenWhenChosen() {
        assertEquals(HomeLayout.TABS, resolveHomeLayout(MainView.DASHBOARD, isDesktopOrWeb = false, widthDp = 1200f))
    }

    @Test
    fun tabsInNarrowWindow() {
        assertEquals(HomeLayout.TABS, resolveHomeLayout(MainView.DASHBOARD, isDesktopOrWeb = true, widthDp = 700f))
    }
}
