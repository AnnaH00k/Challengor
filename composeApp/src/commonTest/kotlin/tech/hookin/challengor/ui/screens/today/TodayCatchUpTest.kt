package tech.hookin.challengor.ui.screens.today

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodayCatchUpTest {
    private val jan1 = LocalDate(2026, 1, 1)
    private val jan2 = LocalDate(2026, 1, 2)
    private val jan3 = LocalDate(2026, 1, 3)
    private val clock = FakeClock(jan1)
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val challenge = assertNotNull(
        container.challenges.create(
            ChallengeDraft(
                title = "Write and run",
                topicsInput = "Sport",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Run"), TaskDraft("Write", measured = true, target = "1000", unit = "words"))),
            ),
            anna.id,
        ),
    )
    private val participation get() = assertNotNull(container.store.current.activeParticipation(challenge.id, anna.id))
    private val run get() = today().tasks.first { !it.task.isMeasurable }.task
    private val write get() = today().tasks.first { it.task.isMeasurable }.task

    init {
        clock.date = jan3
        // Midday, so time stamps fall on the same calendar day in every time zone.
        clock.advanceMillis(12 * 3_600_000L)
    }

    private fun today() = assertNotNull(container.store.current.todayUiState(anna.id, clock.today(), clock.today()).active.single())

    @Test
    fun offByDefaultTodayOnlyShowsToday() {
        assertEquals(CatchUpMode.OFF, participation.catchUp)
        val day = today()
        assertEquals(1000, day.tasks.first { it.task.isMeasurable }.dueAmount)
    }

    @Test
    fun nextDayBringsBackMissedAmountsButNotBoxes() {
        container.challenges.logAmount(participation.id, write.id, jan1, 600)
        container.challenges.logAmount(participation.id, write.id, jan2, 1000)
        container.challenges.setCatchUp(participation.id, CatchUpMode.NEXT_DAY)

        val day = today()
        val writing = day.tasks.first { it.task.isMeasurable }
        assertEquals(400, writing.catchUp)
        assertEquals(1400, writing.dueAmount)
        assertEquals(2, day.tasks.size, "the missed runs of Jan 1 and 2 don't come back")
        assertFalse(day.allDone)
    }

    @Test
    fun reachingMoreThanTheTargetCompletesTheTask() {
        container.challenges.logAmount(participation.id, write.id, jan3, 1500)
        assertTrue(today().tasks.first { it.task.isMeasurable }.isComplete)
    }

    @Test
    fun restartStartsAFreshWindowAndKeepsTheSetting() {
        container.challenges.setCatchUp(participation.id, CatchUpMode.NEXT_WEEK)
        val old = participation
        val fresh = assertNotNull(container.challenges.restart(challenge.id, anna.id))
        assertEquals(jan3, fresh.startDate)
        assertEquals(CatchUpMode.NEXT_WEEK, fresh.catchUp)
        assertTrue(container.store.current.participations.first { it.id == old.id }.left)
        assertNull(container.store.current.participations.firstOrNull { it.id != fresh.id && !it.left })
        assertEquals(0, today().tasks.first { it.task.isMeasurable }.catchUp, "nothing missed in the new run")
    }
}
