package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility

/**
 * One task as typed into the form. A task with [measured] = true has a daily [target] amount
 * in a [unit] (e.g. 1000 words); fields are text so they can be empty while typing.
 * A [timed] task is measured in minutes and tracked with a timer; its [unit] is ignored.
 * Its target is typed as [hours] plus minutes in [target], e.g. 8 h for a sleep goal.
 * [id] is set when editing an existing task, so participants' entries for it are kept.
 * [repeat] says how often a repeating task (key `null` in [ChallengeDraft.tasks]) is due; tasks of one
 * plan day ignore it.
 * [linkedTaskId] makes it a shared task: it counts the time tracked on that task of another challenge
 * ([linkedFrom] is that challenge's title, for the form). Such a task is a checkbox or a timed goal.
 * [ownSources] lets each participant choose their own challenges or tasks whose time counts for it;
 * only kept for timed tasks that aren't linked, see [allowsOwnSources].
 * [countedFrom] is the form user's own choice for such a task: their challenges and tasks whose time
 * fills it (saved on their participation, see `Participation.countedFrom`), see [savedCountedFrom].
 */
data class TaskDraft(
    val title: String = "",
    val measured: Boolean = false,
    val target: String = "",
    val unit: String = "",
    val id: String? = null,
    val timed: Boolean = false,
    /** Hours part of a timed task's daily target; [target] then holds the remaining minutes. */
    val hours: String = "",
    val repeat: RecurrenceDraft = RecurrenceDraft(),
    val linkedTaskId: String? = null,
    val linkedFrom: String = "",
    val ownSources: Boolean = false,
    val countedFrom: CountedSources = CountedSources(),
) {
    val isLinked: Boolean get() = linkedTaskId != null

    /** [ownSources] as it is saved: only a timed task that isn't linked can count time from elsewhere. */
    val allowsOwnSources: Boolean get() = ownSources && isTimed && !isLinked
    val isTimed: Boolean get() = measured && timed

    /** [countedFrom] as it is saved: empty unless the task [allowsOwnSources]. */
    val savedCountedFrom: CountedSources get() = if (allowsOwnSources) countedFrom else CountedSources()
    val targetValue: Int?
        get() = when {
            isTimed -> {
                val h = hours.trim().toIntOrNull()
                val m = target.trim().toIntOrNull()
                if (h == null && m == null) null else (h ?: 0) * 60 + (m ?: 0)
            }
            measured -> target.trim().toIntOrNull()
            else -> null
        }
    val unitValue: String? get() = when {
        isTimed -> TIME_UNIT
        measured -> unit.trim()
        else -> null
    }
}

/** Start of the made-up window that plan totals of "starts when you join" challenges are estimated on. */
private val REFERENCE_MONDAY = LocalDate(2024, 1, 1)

/** Unit of timed tasks; their targets and amounts are whole minutes. */
const val TIME_UNIT = "minutes"

/** Longest daily target of a timed task: a whole day. */
const val MAX_TIMED_TARGET_MINUTES = 24 * 60

/** Everything a user enters to create a challenge, before it gets ids and timestamps. */
data class ChallengeDraft(
    val title: String = "",
    val description: String = "",
    val topicsInput: String = "",
    val scheduleMode: ScheduleMode = ScheduleMode.DAILY_REPEAT,
    val timing: Timing = Timing.Relative(30),
    val visibility: Visibility = Visibility.PUBLIC,
    /**
     * Tasks per plan day; key `null` holds the repeating tasks: all tasks of a
     * [ScheduleMode.DAILY_REPEAT] challenge, the "Repeating tasks" on top of a day plan.
     */
    val tasks: Map<Int?, List<TaskDraft>> = emptyMap(),
    /** Participants can write a diary line per day. */
    val notesEnabled: Boolean = true,
    /** Participants can add progress photos per day. */
    val photosEnabled: Boolean = true,
    /** A project for time tracking: no daily checklist, open-ended, plain tasks. See `Challenge.trackingOnly`. */
    val trackingOnly: Boolean = false,
) {
    val topics: List<String> get() = parseTopics(topicsInput)

    /** Tasks with a title that apply to the chosen [scheduleMode] and plan length, titles trimmed. */
    val cleanTasks: Map<Int?, List<TaskDraft>>
        get() = tasks
            .filterKeys { day ->
                when (scheduleMode) {
                    ScheduleMode.DAILY_REPEAT -> day == null
                    ScheduleMode.DAY_PLAN -> day == null || day in 0 until timing.planDays
                }
            }
            .mapValues { (day, drafts) ->
                drafts
                    .map { it.copy(title = it.title.trim()) }
                    // Tasks of one plan day belong to that day, so they never repeat.
                    .map { if (day != null) it.copy(repeat = RecurrenceDraft()) else it }
                    .filter { it.title.isNotEmpty() }
            }
            .filterValues { it.isNotEmpty() }

    /**
     * Total amount per unit over the whole plan, e.g. "words" to 100,000 for 1,000 words × 100 days.
     * Empty while the timing is invalid.
     */
    val goals: Map<String, Long>
        get() {
            if (timing.validate() != null || timing.planDays == 0) return emptyMap()
            return cleanTasks
                .flatMap { (day, drafts) ->
                    drafts.mapNotNull { task ->
                        val target = task.targetValue ?: return@mapNotNull null
                        val unit = task.unitValue?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                        unit to target.toLong() * repeatsOf(task, day)
                    }
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, amounts) -> amounts.sum() }
        }

    /**
     * How often [task] comes up in the plan. For "starts when you join" the weekdays aren't known yet,
     * so rules tied to weekdays or months are counted from a Monday: a close estimate.
     */
    private fun repeatsOf(task: TaskDraft, day: Int?): Int {
        // A task of one plan day comes up once; repeating tasks (also those of a day plan) by their rule.
        if (day != null) return 1
        val recurrence = task.repeat.toRecurrence(REFERENCE_MONDAY)
        if (recurrence?.validate() != null) return 0
        val window = when (val t = timing) {
            is Timing.Fixed -> DateWindow(t.startDate, t.endDate)
            else -> {
                val start = (recurrence as? Recurrence.EveryNDays)?.anchor ?: REFERENCE_MONDAY
                DateWindow(start, start.plus(timing.planDays - 1, DateTimeUnit.DAY))
            }
        }
        return plannedOccurrences(recurrence, window)
    }

    companion object {
        /** The form contents of an existing challenge, for editing it. */
        fun from(
            challenge: Challenge,
            tasks: List<TaskTemplate>,
            /** The editing user's own choice of what counts for a task, by the task's id. */
            countedFrom: (taskId: String) -> CountedSources = { CountedSources() },
            /** Title of the challenge a linked task's original belongs to, by the original's id. */
            linkedFrom: (taskId: String) -> String = { "" },
        ) = ChallengeDraft(
            title = challenge.title,
            description = challenge.description,
            topicsInput = challenge.topics.joinToString(", "),
            scheduleMode = challenge.scheduleMode,
            timing = challenge.timing,
            visibility = challenge.visibility,
            notesEnabled = challenge.notesEnabled,
            photosEnabled = challenge.photosEnabled,
            trackingOnly = challenge.trackingOnly,
            tasks = tasks
                .filter { !it.deleted && it.challengeId == challenge.id }
                .sortedBy { it.position }
                .groupBy { it.dayIndex }
                .mapValues { (_, list) ->
                    list.map { task ->
                        val target = task.target
                        val timedHours = if (task.timed && target != null) target / 60 else 0
                        TaskDraft(
                            title = task.title,
                            measured = target != null,
                            // Timed: 480 -> 8 h and no minutes, 90 -> 1 h 30 min.
                            target = when {
                                target == null -> ""
                                !task.timed -> target.toString()
                                timedHours > 0 && target % 60 == 0 -> ""
                                else -> (target % 60).toString()
                            },
                            unit = task.unit.orEmpty(),
                            id = task.id,
                            timed = task.timed,
                            hours = if (timedHours > 0) timedHours.toString() else "",
                            repeat = RecurrenceDraft.from(task.recurrence),
                            linkedTaskId = task.linkedTaskId,
                            linkedFrom = task.linkedTaskId?.let(linkedFrom).orEmpty(),
                            ownSources = task.ownSources,
                            countedFrom = countedFrom(task.id),
                        )
                    }
                },
        )
    }

    /**
     * Returns the first problem as a user-facing message, or `null` if the draft can be saved.
     * [keptTiming] is the edited challenge's current window: keeping it is always fine, even if it is
     * longer than a new challenge may be (e.g. years of history imported from Clockify).
     */
    fun validate(keptTiming: Timing? = null): String? {
        val measured = cleanTasks.values.flatten().filter { it.measured }
        return when {
            title.isBlank() -> "Please enter a title"
            topics.isEmpty() -> "Add at least one topic"
            else -> timing.takeIf { it != keptTiming }?.validate()
                ?: when {
                    cleanTasks.isEmpty() -> "Add at least one task"
                    measured.any { (it.targetValue ?: 0) <= 0 } -> "The daily target must be a positive number"
                    measured.any { it.isTimed && (it.targetValue ?: 0) > MAX_TIMED_TARGET_MINUTES } -> "A day only has 24 hours"
                    measured.any { it.unitValue.isNullOrEmpty() } -> "Please enter a unit, e.g. words or km"
                    measured.any { it.isLinked && !it.isTimed } -> "A task from another challenge can only track time"
                    else -> cleanTasks.values.flatten().firstNotNullOfOrNull { it.repeat.validate() }
                }
        }
    }
}
