package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class MainViewPreferenceTest {
    @Test
    fun tabsAreTheDefault() {
        assertEquals(MainView.TABS, testContainer().preferences.mainView.value)
    }

    @Test
    fun chosenMainViewIsKeptAcrossRestarts() {
        val settings = MapSettings()
        val preferences = testContainer(settings).preferences
        preferences.setMainView(MainView.DASHBOARD)
        assertEquals(MainView.DASHBOARD, preferences.mainView.value)
        assertEquals(MainView.DASHBOARD, testContainer(settings).preferences.mainView.value, "read back after restart")
    }

    @Test
    fun unknownStoredValueFallsBackToTabs() {
        val settings = MapSettings()
        settings.putString("main_view", "GRID")
        assertEquals(MainView.TABS, testContainer(settings).preferences.mainView.value)
    }
}
