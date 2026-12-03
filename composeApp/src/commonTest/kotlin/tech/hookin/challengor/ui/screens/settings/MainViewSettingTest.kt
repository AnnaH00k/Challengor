package tech.hookin.challengor.ui.screens.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainViewSettingTest {
    @Test
    fun shownOnDesktopAndWeb() {
        assertTrue(showsMainViewSetting(isDesktopOrWeb = true))
    }

    @Test
    fun hiddenOnPhones() {
        assertFalse(showsMainViewSetting(isDesktopOrWeb = false))
    }
}
