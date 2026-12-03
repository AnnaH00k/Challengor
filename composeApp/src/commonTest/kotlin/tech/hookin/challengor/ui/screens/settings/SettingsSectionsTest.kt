package tech.hookin.challengor.ui.screens.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsSectionsTest {
    @Test
    fun adminBoardOnlyForAdminsAndDeletingComesLast() {
        val user = settingsSections(isAdmin = false)
        val admin = settingsSections(isAdmin = true)
        assertFalse(SettingsSection.ADMIN in user)
        assertTrue(SettingsSection.ADMIN in admin)
        assertEquals(SettingsSection.ACCOUNT, user.first())
        assertEquals(SettingsSection.DATA, user.last())
        assertEquals(SettingsSection.DATA, admin.last())
        assertEquals(SettingsSection.entries.toSet() - SettingsSection.ADMIN, user.toSet())
    }

    @Test
    fun helpWithTheIntroComesRightAfterTheAccount() {
        assertEquals(SettingsSection.HELP, settingsSections(isAdmin = false)[1])
    }

    @Test
    fun remindersHiddenWhereThePlatformCantNotify() {
        assertTrue(SettingsSection.NOTIFICATIONS in settingsSections(isAdmin = false))
        assertFalse(SettingsSection.NOTIFICATIONS in settingsSections(isAdmin = false, notificationsSupported = false))
    }
}
