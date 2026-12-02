package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppPreferencesTest {
    private val settings = MapSettings()

    @Test
    fun darkIsTheDefault() {
        assertEquals(AppTheme.DARK, AppPreferences(settings).theme.value)
    }

    @Test
    fun chosenThemeIsKeptAcrossRestarts() {
        val preferences = AppPreferences(settings)
        preferences.setTheme(AppTheme.LIGHT)
        assertEquals(AppTheme.LIGHT, preferences.theme.value)
        assertEquals(AppTheme.LIGHT, AppPreferences(settings).theme.value, "read back after restart")
    }

    @Test
    fun undergroundThemeIsKeptAcrossRestarts() {
        AppPreferences(settings).setTheme(AppTheme.UNDERGROUND)
        assertEquals(AppTheme.UNDERGROUND, AppPreferences(settings).theme.value)
    }

    @Test
    fun unknownStoredValueFallsBackToDark() {
        settings.putString("theme", "PURPLE")
        assertEquals(AppTheme.DARK, AppPreferences(settings).theme.value)
    }

    @Test
    fun todayAdFreeLastsOnlyForThatDayAndSurvivesRestarts() {
        val day = LocalDate(2026, 11, 28)
        assertFalse(AppPreferences(settings).isTodayAdFree(day))
        AppPreferences(settings).setTodayAdFree(day)
        val restarted = AppPreferences(settings)
        assertTrue(restarted.isTodayAdFree(day), "read back after restart")
        assertFalse(restarted.isTodayAdFree(LocalDate(2026, 11, 29)), "ads are back the next day")
    }
}
