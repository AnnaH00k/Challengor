package tech.hookin.challengor.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.data.isLightPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeSpecsTest {

    /** Text and buttons must stay readable: 4.5:1 for text (WCAG AA), 3:1 for buttons against the surface. */
    private fun assertReadable(name: String, scheme: ColorScheme) {
        val text = contrast(scheme.onSurface, scheme.surface)
        assertTrue(text >= 4.5f, "$name: text on surface has contrast $text")
        val button = contrast(scheme.primary, scheme.surface)
        assertTrue(button >= 3f, "$name: buttons on surface have contrast $button")
        val buttonText = contrast(scheme.onPrimary, scheme.primary)
        assertTrue(buttonText >= 4.5f, "$name: text on buttons has contrast $buttonText")
    }

    private val newThemes = AppTheme.entries - setOf(AppTheme.DARK, AppTheme.LIGHT, AppTheme.UNDERGROUND)

    @Test
    fun everyNewThemeIsReadableOnThePageAndOnCards() {
        newThemes.forEach { theme ->
            val spec = theme.spec()
            assertReadable("$theme page", spec.page)
            assertReadable("$theme cards", spec.card)
        }
    }

    @Test
    fun individualisedThemeStaysReadableWhateverIsPicked() {
        val picks = listOf(Color.White, Color.Black, Color(0xFF808080), Color(0xFFFFEB3B), Color(0xFF0000FF), Color(0xFFFF4081))
        for (page in picks) for (card in picks) for (accent in picks) {
            val custom = CustomThemeColors(page.toArgb(), card.toArgb(), accent.toArgb())
            val spec = AppTheme.CUSTOM.spec(custom)
            assertReadable("custom $page/$card/$accent page", spec.page)
            assertReadable("custom $page/$card/$accent cards", spec.card)
        }
    }

    @Test
    fun ownTextColoursAreUsedAsTheyAreEvenWhenHardToRead() {
        val grey = Color(0xFF777777)
        val custom = CustomThemeColors(
            page = Color(0xFF808080).toArgb(),
            card = Color.White.toArgb(),
            accent = Color.Blue.toArgb(),
            pageText = grey.toArgb(),
            cardText = Color.Red.toArgb(),
        )
        val spec = AppTheme.CUSTOM.spec(custom)
        assertEquals(grey, spec.page.onSurface)
        assertEquals(grey, spec.page.onBackground)
        assertEquals(Color.Red, spec.card.onSurface)
    }

    @Test
    fun themesWithABackdropLetItShowThroughThePage() {
        AppTheme.entries.forEach { theme ->
            val spec = theme.spec()
            if (spec.backdrop == Backdrop.NONE) {
                assertEquals(spec.page.surface, spec.page.background, "$theme: solid page")
            } else {
                assertEquals(Color.Transparent, spec.page.background, "$theme: backdrop shows through")
            }
        }
    }

    @Test
    fun lightFlagMatchesThePageColour() {
        AppTheme.entries.forEach { theme ->
            val spec = theme.spec()
            assertEquals(isLightPage(theme, CustomThemeColors()), spec.isLight, "$theme")
            val darkText = contrast(Color.Black, spec.pageColor) > contrast(Color.White, spec.pageColor)
            assertEquals(spec.isLight, darkText, "$theme: light flag fits the page colour")
        }
    }

    @Test
    fun everyThemeHasAName() {
        assertEquals(AppTheme.entries.size, AppTheme.entries.map { it.label }.toSet().size)
    }
}
