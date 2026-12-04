package tech.hookin.challengor.notifications

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import tech.hookin.challengor.data.DemoData
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.measureTimedValue

/** Four years of demo data must plan quickly; it runs again after every tick of a task. */
class PlannerTimingTest {
    @OptIn(ExperimentalTime::class)
    @Test
    fun planningTheDemoDataIsFast() {
        val zone = TimeZone.UTC
        val today = LocalDate(2026, 11, 28)
        val now = today.atStartOfDayIn(zone).toEpochMilliseconds() + 5 * 3_600_000L
        val state = DemoData.build(today, zone, now).state
        repeat(3) { NotificationPlanner.plan(state, NotificationSettings(), now, zone, 7) } // warm up
        val (plan, time) = measureTimedValue { NotificationPlanner.plan(state, NotificationSettings(), now, zone, 7) }
        assertTrue(plan.isNotEmpty())
        // Was ~570 ms before day tasks were cached per date; generous bound against slow CI machines.
        assertTrue(time < 250.milliseconds, "planning took $time")
    }
}
