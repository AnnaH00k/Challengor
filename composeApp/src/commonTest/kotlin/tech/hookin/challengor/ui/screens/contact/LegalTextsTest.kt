package tech.hookin.challengor.ui.screens.contact

import kotlin.test.Test
import kotlin.test.assertTrue

class LegalTextsTest {
    @Test
    fun operatorDetailsAndLinksAreNotEmpty() {
        (LegalTexts.operatorAddress + LegalTexts.CONTACT_EMAIL + LegalTexts.SUPPORT_URL + LegalTexts.WEBSITE_URL)
            .forEach { assertTrue(it.isNotBlank()) }
        assertTrue(LegalTexts.SUPPORT_URL.startsWith("https://"))
    }

    @Test
    fun everySectionHasATitleAndText() {
        (LegalTexts.impressum + LegalTexts.privacy).forEach { section ->
            assertTrue(section.title.isNotBlank())
            assertTrue(section.paragraphs.isNotEmpty() && section.paragraphs.all { it.isNotBlank() }, section.title)
        }
    }

    @Test
    fun textsContainTheRequiredParts() {
        val impressum = LegalTexts.impressum.joinToString { it.title + it.paragraphs }
        assertTrue("§ 5 DDG" in impressum)
        assertTrue("§ 18 Abs. 2 MStV" in impressum)
        val privacy = LegalTexts.privacy.joinToString { it.title + it.paragraphs }
        assertTrue(LegalTexts.LAST_UPDATED in privacy)
        assertTrue("Art. 77" in privacy)
        assertTrue(LegalTexts.CONTACT_EMAIL in privacy)
    }
}
