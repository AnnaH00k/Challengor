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
    fun newThemesAreKeptAcrossRestarts() {
        AppPreferences(settings).setTheme(AppTheme.OCEAN)
        assertEquals(AppTheme.OCEAN, AppPreferences(settings).theme.value)
    }

    @Test
    fun removedThemeFallsBackToDark() {
        settings.putString("theme", "JUNGLE")
        assertEquals(AppTheme.DARK, AppPreferences(settings).theme.value)
    }

    @Test
    fun customColoursAreKeptAcrossRestarts() {
        val colours = CustomThemeColors(
            page = 0xFF112233.toInt(), card = 0xFFFFEEDD.toInt(), accent = 0xFFFF0066.toInt(),
            pageText = 0xFFEEEEEE.toInt(), cardText = null,
        )
        AppPreferences(settings).setCustomTheme(colours)
        assertEquals(colours, AppPreferences(settings).customTheme.value)
    }

    @Test
    fun damagedCustomColoursFallBackToTheDefaults() {
        settings.putString("custom_theme", "not json")
        assertEquals(CustomThemeColors(), AppPreferences(settings).customTheme.value)
    }

    @Test
    fun theRemovedWhiteThemeFallsBackToDark() {
        settings.putString("theme", "REALISM")
        assertEquals(AppTheme.DARK, AppPreferences(settings).theme.value)
    }

    @Test
    fun lightPagesAreRecognised() {
        assertTrue(isLightPage(AppTheme.LIGHT, CustomThemeColors()))
        assertFalse(isLightPage(AppTheme.OCEAN, CustomThemeColors()))
        assertTrue(isLightPage(AppTheme.CUSTOM, CustomThemeColors(page = 0xFFFFFFFF.toInt())))
        assertFalse(isLightPage(AppTheme.CUSTOM, CustomThemeColors(page = 0xFF000000.toInt())))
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
