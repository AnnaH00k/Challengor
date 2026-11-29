package tech.hookin.challengor.domain

import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChallengeDraftTest {
    private val valid = ChallengeDraft(
        title = "Run",
        topicsInput = "Sport",
        tasks = mapOf(null to listOf(TaskDraft("Run 5 km"))),
    )

    private val writing = valid.copy(
        title = "Write",
        timing = Timing.Relative(100),
        tasks = mapOf(null to listOf(TaskDraft("Write", measured = true, target = "1000", unit = " words "))),
    )

    @Test
    fun validDraft() {
        assertNull(valid.validate())
        assertNull(writing.validate())
    }

    @Test
    fun errorsInOrder() {
        assertEquals("Please enter a title", valid.copy(title = " ").validate())
        assertEquals("Add at least one topic", valid.copy(topicsInput = " , ").validate())
        assertEquals("Add at least one task", valid.copy(tasks = mapOf(null to listOf(TaskDraft("  ")))).validate())
        assertEquals(Timing.Relative(0).validate(), valid.copy(timing = Timing.Relative(0)).validate())
    }

    @Test
    fun measuredTasksNeedTargetAndUnit() {
        fun with(task: TaskDraft) = writing.copy(tasks = mapOf(null to listOf(task))).validate()
        assertEquals("The daily target must be a positive number", with(TaskDraft("Write", measured = true, target = "", unit = "words")))
        assertEquals("The daily target must be a positive number", with(TaskDraft("Write", measured = true, target = "0", unit = "words")))
        assertEquals("Please enter a unit, e.g. words or km", with(TaskDraft("Write", measured = true, target = "1000", unit = " ")))
        assertNull(with(TaskDraft("Write", measured = false, target = "abc")), "fields of unmeasured tasks are ignored")
    }

    @Test
    fun goalIsDailyTargetTimesDays() {
        assertEquals(mapOf("words" to 100_000L), writing.goals)

        val plan = writing.copy(
            scheduleMode = ScheduleMode.DAY_PLAN,
            timing = Timing.Relative(3),
            tasks = mapOf(
                0 to listOf(TaskDraft("Run", measured = true, target = "5", unit = "km")),
                2 to listOf(TaskDraft("Run", measured = true, target = "8", unit = "km")),
            ),
        )
        assertEquals(mapOf("km" to 13L), plan.goals)
    }

    @Test
    fun draftFromAnExistingChallengeRoundTrips() {
        val challenge = Challenge(
            id = "c1", creatorId = "u1", title = "Write", description = "Daily", topics = listOf("writing", "books"),
            visibility = Visibility.LINK_ONLY, scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Relative(100), createdAt = 0, updatedAt = 0,
        )
        val tasks = listOf(
            TaskTemplate("t2", "c1", null, "Read", 1, 0),
            TaskTemplate("t1", "c1", null, "Write", 0, 0, target = 1000, unit = "words"),
            TaskTemplate("t3", "c1", null, "Old", 2, 0, deleted = true),
        )
        val draft = ChallengeDraft.from(challenge, tasks)
        assertEquals("writing, books", draft.topicsInput)
        assertEquals(
            listOf(TaskDraft("Write", true, "1000", "words", "t1"), TaskDraft("Read", id = "t2")),
            draft.tasks.getValue(null),
        )
        assertNull(draft.validate())
        assertEquals(mapOf("words" to 100_000L), draft.goals)
    }

    @Test
    fun cleanTasksKeepOnlyTasksOfTheChosenMode() {
        val draft = valid.copy(
            scheduleMode = ScheduleMode.DAY_PLAN,
            timing = Timing.Relative(2),
            tasks = mapOf(
                null to listOf(TaskDraft("daily")),
                0 to listOf(TaskDraft(" a "), TaskDraft("")),
                1 to emptyList(),
                5 to listOf(TaskDraft("too late")),
            ),
        )
        assertEquals(mapOf<Int?, List<TaskDraft>>(0 to listOf(TaskDraft("a"))), draft.cleanTasks)
        assertEquals(mapOf<Int?, List<TaskDraft>>(null to listOf(TaskDraft("Run 5 km"))), valid.cleanTasks)
    }

    @Test
    fun timedTargetsTakeHoursAndMinutes() {
        fun timed(hours: String, minutes: String) = TaskDraft("Sleep", measured = true, target = minutes, timed = true, hours = hours)
        assertEquals(480, timed("8", "").targetValue)
        assertEquals(90, timed("1", "30").targetValue)
        assertEquals(45, timed("", "45").targetValue)
        assertNull(timed("", "").targetValue)

        fun with(task: TaskDraft) = writing.copy(tasks = mapOf(null to listOf(task))).validate()
        assertNull(with(timed("24", "")))
        assertEquals("A day only has 24 hours", with(timed("25", "")))
        assertEquals("A day only has 24 hours", with(timed("23", "61")))
        assertEquals("The daily target must be a positive number", with(timed("", "")))
    }

    @Test
    fun timedTargetSplitsIntoHoursWhenEditing() {
        val challenge = Challenge(
            id = "c1", creatorId = "u1", title = "Rest", description = "", topics = listOf("sleep"),
            visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Relative(30), createdAt = 0, updatedAt = 0,
        )
        val tasks = listOf(
            TaskTemplate("t1", "c1", null, "Sleep", 0, 0, target = 480, unit = TIME_UNIT, timed = true),
            TaskTemplate("t2", "c1", null, "Walk", 1, 0, target = 90, unit = TIME_UNIT, timed = true),
            TaskTemplate("t3", "c1", null, "Read", 2, 0, target = 10, unit = TIME_UNIT, timed = true),
        )
        val drafts = ChallengeDraft.from(challenge, tasks).tasks.getValue(null)
        assertEquals(listOf("8" to "", "1" to "30", "" to "10"), drafts.map { it.hours to it.target })
        assertEquals(listOf(480, 90, 10), drafts.map { it.targetValue })
    }

    @Test
    fun diaryIsOnByDefaultAndKeptWhenEditing() {
        assertEquals(true to true, ChallengeDraft().let { it.notesEnabled to it.photosEnabled })
        val challenge = Challenge(
            id = "c1", creatorId = "u1", title = "Sleep", description = "", topics = listOf("sleep"),
            visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Relative(30), createdAt = 0, updatedAt = 0, photosEnabled = false,
        )
        val draft = ChallengeDraft.from(challenge, emptyList())
        assertEquals(true to false, draft.notesEnabled to draft.photosEnabled)
    }

    @Test
    fun repeatRuleIsValidatedAndRoundTrips() {
        fun with(repeat: RecurrenceDraft) = valid.copy(tasks = mapOf(null to listOf(TaskDraft("Run", repeat = repeat))))
        assertEquals("Pick at least one weekday", with(RecurrenceDraft(RepeatKind.WEEKDAYS)).validate())
        assertEquals("Pick 1 to 7 times per week", with(RecurrenceDraft(RepeatKind.TIMES_PER_WEEK, count = "")).validate())
        assertNull(with(RecurrenceDraft(RepeatKind.TIMES_PER_WEEK, count = "3")).validate())

        val anchor = kotlinx.datetime.LocalDate(2026, 1, 1)
        val stored = RecurrenceDraft(RepeatKind.EVERY_N_DAYS, count = "2").toRecurrence(anchor)
        assertEquals(Recurrence.EveryNDays(2, anchor), stored)
        val challenge = Challenge(
            id = "c1", creatorId = "u1", title = "Run", description = "", topics = listOf("sport"),
            visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Relative(30), createdAt = 0, updatedAt = 0,
        )
        val task = TaskTemplate("t1", "c1", null, "Run", 0, updatedAt = 0, recurrence = stored)
        val repeat = ChallengeDraft.from(challenge, listOf(task)).tasks.getValue(null).single().repeat
        assertEquals(RecurrenceDraft(RepeatKind.EVERY_N_DAYS, count = "2", anchor = anchor), repeat)
        assertEquals(stored, repeat.toRecurrence(kotlinx.datetime.LocalDate(2030, 1, 1)), "the anchor is kept")
    }

    @Test
    fun dayPlanTasksDropTheirRepeatRule() {
        val draft = valid.copy(
            scheduleMode = ScheduleMode.DAY_PLAN,
            timing = Timing.Relative(2),
            tasks = mapOf(0 to listOf(TaskDraft("Run", repeat = RecurrenceDraft(RepeatKind.WEEKDAYS)))),
        )
        assertNull(draft.validate(), "an empty weekday rule doesn't matter for a day plan")
        assertEquals(RecurrenceDraft(), draft.cleanTasks.getValue(0).single().repeat)
    }

    @Test
    fun goalsCountOnlyTheDaysATaskRepeats() {
        val draft = valid.copy(
            timing = Timing.Fixed(kotlinx.datetime.LocalDate(2026, 1, 5), kotlinx.datetime.LocalDate(2026, 1, 18)),
            tasks = mapOf(
                null to listOf(
                    TaskDraft("Run", measured = true, target = "5", unit = "km", repeat = RecurrenceDraft(RepeatKind.TIMES_PER_WEEK, count = "3")),
                ),
            ),
        )
        assertEquals(mapOf("km" to 30L), draft.goals)
    }
}
