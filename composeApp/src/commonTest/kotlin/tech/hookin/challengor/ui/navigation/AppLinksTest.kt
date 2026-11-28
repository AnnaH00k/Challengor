package tech.hookin.challengor.ui.navigation

import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLinksTest {
    @AfterTest
    fun clear() = AppLinks.consumeDiary()

    @Test
    fun diaryLinksAskForANoteOrAPhoto() {
        AppLinks.open("challengor://diary?kind=note&p=demo-run-read&d=2026-11-28")
        assertEquals(DiaryRequest("demo-run-read", LocalDate(2026, 11, 28), DiaryRequest.Kind.NOTE), AppLinks.diary.value)

        AppLinks.open("challengor://diary?kind=photo&p=abc&d=2026-11-29")
        assertEquals(DiaryRequest.Kind.PHOTO, AppLinks.diary.value?.kind)
    }

    @Test
    fun badOrForeignLinksOnlyOpenToday() {
        listOf(
            "challengor://diary?kind=note&p=../../etc&d=2026-11-28",
            "challengor://diary?kind=video&p=abc&d=2026-11-28",
            "challengor://diary?kind=note&p=abc&d=tomorrow",
            "challengor://diary?kind=note",
            "https://example.com/diary?kind=note&p=abc&d=2026-11-28",
        ).forEach { url ->
            AppLinks.open(url)
            assertNull(AppLinks.diary.value, url)
        }
    }
}
