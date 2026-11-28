package tech.hookin.challengor.domain

import tech.hookin.challengor.model.Challenge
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
) {
    val isTimed: Boolean get() = measured && timed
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
    /** Tasks per plan day; key `null` holds the daily repeating tasks. */
    val tasks: Map<Int?, List<TaskDraft>> = emptyMap(),
    /** Participants can write a diary line per day. */
    val notesEnabled: Boolean = true,
    /** Participants can add progress photos per day. */
    val photosEnabled: Boolean = true,
) {
    val topics: List<String> get() = parseTopics(topicsInput)

    /** Tasks with a title that apply to the chosen [scheduleMode] and plan length, titles trimmed. */
    val cleanTasks: Map<Int?, List<TaskDraft>>
        get() = tasks
            .filterKeys { day ->
                when (scheduleMode) {
                    ScheduleMode.DAILY_REPEAT -> day == null
                    ScheduleMode.DAY_PLAN -> day != null && day in 0 until timing.planDays
                }
            }
            .mapValues { (_, drafts) -> drafts.map { it.copy(title = it.title.trim()) }.filter { it.title.isNotEmpty() } }
            .filterValues { it.isNotEmpty() }

    /**
     * Total amount per unit over the whole plan, e.g. "words" to 100,000 for 1,000 words × 100 days.
     * Empty while the timing is invalid.
     */
    val goals: Map<String, Long>
        get() {
            if (timing.validate() != null) return emptyMap()
            val repeats = if (scheduleMode == ScheduleMode.DAILY_REPEAT) timing.planDays else 1
            return cleanTasks.values.flatten()
                .filter { it.targetValue != null && !it.unitValue.isNullOrEmpty() }
                .groupBy { it.unitValue!! }
                .mapValues { (_, drafts) -> drafts.sumOf { it.targetValue!!.toLong() } * repeats }
        }

    companion object {
        /** The form contents of an existing challenge, for editing it. */
        fun from(challenge: Challenge, tasks: List<TaskTemplate>) = ChallengeDraft(
            title = challenge.title,
            description = challenge.description,
            topicsInput = challenge.topics.joinToString(", "),
            scheduleMode = challenge.scheduleMode,
            timing = challenge.timing,
            visibility = challenge.visibility,
            notesEnabled = challenge.notesEnabled,
            photosEnabled = challenge.photosEnabled,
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
                        )
                    }
                },
        )
    }

    /** Returns the first problem as a user-facing message, or `null` if the draft can be saved. */
    fun validate(): String? {
        val measured = cleanTasks.values.flatten().filter { it.measured }
        return when {
            title.isBlank() -> "Please enter a title"
            topics.isEmpty() -> "Add at least one topic"
            else -> timing.validate()
                ?: when {
                    cleanTasks.isEmpty() -> "Add at least one task"
                    measured.any { (it.targetValue ?: 0) <= 0 } -> "The daily target must be a positive number"
                    measured.any { it.isTimed && it.targetValue!! > MAX_TIMED_TARGET_MINUTES } -> "A day only has 24 hours"
                    measured.any { it.unitValue.isNullOrEmpty() } -> "Please enter a unit, e.g. words or km"
                    else -> null
                }
        }
    }
}
