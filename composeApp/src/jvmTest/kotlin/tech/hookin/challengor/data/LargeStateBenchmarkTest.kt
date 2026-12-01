package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.screens.calendar.CalendarMode
import tech.hookin.challengor.ui.screens.calendar.calendarUiState
import tech.hookin.challengor.ui.screens.mychallenges.challengesOfUser
import tech.hookin.challengor.ui.screens.profile.mosaicOf
import tech.hookin.challengor.ui.screens.stats.StatsSelection
import tech.hookin.challengor.ui.screens.stats.timeStatsUiState
import tech.hookin.challengor.ui.screens.today.todayUiState
import tech.hookin.challengor.ui.screens.today.tracker.trackerUiState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Screen states over a state the size of a long Clockify history (87 projects, ~800 tasks, ~5,300
 * entries over five years) plus a few ordinary challenges. Prints timings; fails only if a screen
 * takes far longer than it should, so it guards against slow code coming back.
 */
class LargeStateBenchmarkTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val container = testContainer(clock = clock)
    private val user = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))

    init {
        val random = Random(42)
        val rows = StringBuilder("Project,Description,Start Date,Start Time,Duration (h)\n")
        repeat(5_300) {
            val project = if (random.nextInt(4) == 0) 0 else random.nextInt(87)
            val tasks = if (project == 0) 600 else 1 + project % 9
            val date = clock.today().minus(random.nextInt(if (project < 9) 1_800 else 400) + if (project < 9) 0 else 1_400, DateTimeUnit.DAY)
            rows.append("Project $project,Task ${random.nextInt(tasks)},$date,${8 + random.nextInt(10)}:00,01:${random.nextInt(10, 59)}:00\n")
        }
        val clockify = container.clockify
        clockify.import(clockify.preview(listOf(rows.toString().encodeToByteArray()), user.id), user.id)
        repeat(3) { i ->
            container.challenges.create(
                ChallengeDraft(
                    title = "Habit $i",
                    topicsInput = "habits",
                    timing = Timing.Relative(30),
                    tasks = mapOf(null to listOf(TaskDraft("Read"), TaskDraft("Write", measured = true, timed = true, target = "20"))),
                ),
                user.id,
            )
        }
    }

    /** Runs [block] on a fresh copy of the state each time, as after a real change (no lookups kept). */
    private fun time(name: String, limitMs: Long, block: (LocalState) -> Any?): Long {
        block(container.store.current.copy()) // warm-up
        val runs = (1..5).map {
            val state = container.store.current.copy()
            val start = System.nanoTime()
            block(state)
            (System.nanoTime() - start) / 1_000_000
        }
        val median = runs.sorted()[2]
        println("BENCH $name: ${median} ms")
        assertTrue(median < limitMs, "$name took $median ms")
        return median
    }

    @Test
    fun screensStayFast() {
        val state = container.store.current
        val today = clock.today()
        val now = clock.nowMillis()
        println("BENCH state: ${state.challenges.size} challenges, ${state.tasks.size} tasks, ${state.timeEntries.size} entries")
        time("today", 1_000) { state -> state.todayUiState(user.id, today, today) }
        time("streak", 1_000) { state -> state.streakOf(user.id, today, TimeZone.UTC) }
        time("badges", 1_000) { state -> state.badgesOf(user.id, today, TimeZone.UTC) }
        time("my challenges", 1_000) { state -> state.challengesOfUser(user.id, user.id, today) }
        time("moments", 1_000) { state -> state.mosaicOf(user.id, today) }
        time("tracker", 1_000) { state -> state.trackerUiState(user.id, today, now) }
        time("calendar month", 1_000) { state -> state.calendarUiState(user.id, today, CalendarMode.MONTH, today, TimeZone.UTC, now) }
        time("stats all time", 1_000) { state ->
            state.timeStatsUiState(user.id, null, StatsSelection.Custom(DateWindow(LocalDate(2021, 1, 1), today)), today, now)
        }
    }
}
