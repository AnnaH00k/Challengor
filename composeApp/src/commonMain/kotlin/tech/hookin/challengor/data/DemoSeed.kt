package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Fills an empty store with [DemoData]'s four years of "Charlotte" and logs her in, for the web demo (`app/?demo`).
 * Only text data: no photos, collage or work timelapse, since the web keeps no media files.
 * Does nothing when Charlotte is logged in already (the demo tab was reloaded). Anyone else in the demo's own
 * storage, such as an older demo user from a previous version, is replaced. Returns true if it seeded.
 */
fun AppContainer.seedDemo(timeZone: TimeZone = TimeZone.currentSystemDefault()): Boolean {
    if (auth.currentUser()?.id == DemoData.USER_ID) return false
    val today = clock.today()
    val state = DemoData.build(today, timeZone, clock.nowMillis()).state.copy(
        photos = emptyList(),
        timelapses = emptyList(),
        workTimelapses = emptyList(),
    )
    store.update { state }
    markDemoSeen(state, today, timeZone)
    return true
}

/**
 * After seeding demo data: badges earned "over the years" count as seen, so no celebration pops up,
 * and the first-run intro is skipped so the app opens on Today.
 */
fun AppContainer.markDemoSeen(state: LocalState, today: LocalDate, timeZone: TimeZone) {
    val earned = state.badgesOf(DemoData.USER_ID, today, timeZone).filter { it.earned }.map { it.badge.id }
    preferences.initSeenBadges(DemoData.USER_ID, earned)
    preferences.markTutorialSeen()
}
