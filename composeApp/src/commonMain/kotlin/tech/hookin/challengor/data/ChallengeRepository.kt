package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.Earnings
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.windowFor
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ReminderSettings
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.model.newId

/** Creating, joining and ticking off challenges. All writes go to the [LocalStore]. */
class ChallengeRepository(
    private val store: LocalStore,
    private val clock: AppClock,
) {
    /** Creates the challenge and lets the creator join it. Returns `null` if the draft is invalid. */
    fun create(draft: ChallengeDraft, creatorId: String): Challenge? {
        if (draft.validate() != null) return null
        val now = clock.nowMillis()
        val challenge = Challenge(
            id = newId(),
            creatorId = creatorId,
            title = draft.title.trim(),
            description = draft.description.trim(),
            topics = draft.topics,
            visibility = draft.visibility,
            scheduleMode = draft.scheduleMode,
            timing = draft.timing,
            createdAt = now,
            updatedAt = now,
            notesEnabled = draft.notesEnabled,
            photosEnabled = draft.photosEnabled,
            trackingOnly = draft.trackingOnly,
        )
        val anchor = draft.timing.recurrenceAnchor()
        val tasks = draft.cleanTasks.flatMap { (dayIndex, drafts) ->
            drafts.mapIndexed { position, task ->
                TaskTemplate(
                    id = newId(),
                    challengeId = challenge.id,
                    dayIndex = dayIndex,
                    title = task.title,
                    position = position,
                    updatedAt = now,
                    target = task.targetValue,
                    unit = task.unitValue,
                    timed = task.isTimed,
                    recurrence = task.repeat.toRecurrence(anchor),
                    linkedTaskId = store.current.linkableTask(task.linkedTaskId, challenge.id),
                    ownSources = task.allowsOwnSources,
                )
            }
        }
        store.update { it.copy(challenges = it.challenges + challenge, tasks = it.tasks + tasks) }
        val participation = join(challenge.id, creatorId)
        // The creator's own choice of what counts for a task, picked in the form.
        if (participation != null) saveCountedChoices(participation.id, tasks.zip(draft.cleanTasks.values.flatten()))
        return challenge
    }

    /** Saves the form's [TaskDraft.countedFrom] of each (saved task, draft) pair that differs from the stored choice. */
    private fun saveCountedChoices(participationId: String, pairs: List<Pair<TaskTemplate, TaskDraft>>) {
        pairs.forEach { (task, draft) ->
            val participation = store.current.participations.find { it.id == participationId } ?: return
            val sources = draft.savedCountedFrom
            if (store.current.countedSourcesOf(participation, task.id) != sources) setCountedFrom(participationId, task.id, sources)
        }
    }

    /**
     * Saves changes to a challenge. Only the creator may edit; returns `null` otherwise or if the
     * draft is invalid. Tasks that are kept (same id) keep everyone's entries; removed tasks are
     * soft-deleted. If the time window changes, running participations are moved to the new window.
     */
    fun update(challengeId: String, draft: ChallengeDraft, userId: String): Challenge? {
        // The personal challenge is edited task by task, see PersonalTaskRepository.
        val old = store.current.challenge(challengeId)?.takeIf { it.creatorId == userId && !it.personal } ?: return null
        if (draft.validate(keptTiming = old.timing) != null) return null
        val anchor = draft.timing.recurrenceAnchor()
        val now = clock.nowMillis()
        val updated = old.copy(
            title = draft.title.trim(),
            description = draft.description.trim(),
            topics = draft.topics,
            visibility = draft.visibility,
            scheduleMode = draft.scheduleMode,
            timing = draft.timing,
            notesEnabled = draft.notesEnabled,
            photosEnabled = draft.photosEnabled,
            trackingOnly = draft.trackingOnly,
            updatedAt = now,
        )

        var savedPairs: List<Pair<TaskTemplate, TaskDraft>> = emptyList()
        store.update { state ->
            val existing = state.tasksOf(challengeId).associateBy { it.id }
            val reused = mutableSetOf<String>()
            val saved = draft.cleanTasks.flatMap { (dayIndex, drafts) ->
                drafts.mapIndexed { position, task ->
                    // An id can only be reused once (e.g. after "copy previous day" in an old form).
                    val base = task.id?.takeIf { it in existing && reused.add(it) }?.let(existing::getValue)
                    (base ?: TaskTemplate(newId(), challengeId, dayIndex, task.title, position, updatedAt = now)).copy(
                        dayIndex = dayIndex,
                        title = task.title,
                        position = position,
                        target = task.targetValue,
                        unit = task.unitValue,
                        timed = task.isTimed,
                        recurrence = task.repeat.toRecurrence(anchor),
                        linkedTaskId = state.linkableTask(task.linkedTaskId, challengeId),
                        ownSources = task.allowsOwnSources,
                        updatedAt = now,
                        deleted = false,
                    )
                }
            }
            savedPairs = saved.zip(draft.cleanTasks.values.flatten())
            val removed = existing.values.filter { it.id !in reused }.map { it.copy(deleted = true, updatedAt = now) }
            val changedTaskIds = (saved + removed).mapTo(HashSet()) { it.id }

            val changed = state.copy(
                challenges = state.challenges.map { if (it.id == challengeId) updated else it },
                tasks = state.tasks.filterNot { it.id in changedTaskIds } + saved + removed,
                participations = state.participations.map { p ->
                    if (p.challengeId == challengeId && !p.left) p.rescheduled(old.timing, updated.timing, now) else p
                },
            )
            changed.participations
                .filter { it.challengeId == challengeId && !it.left }
                // A task that stops (or starts again) counting the participants' own choices follows them.
                .fold(changed) { acc, p -> acc.withLinkedTime(p, now).withCountedTime(p, p.countedFrom.keys, now) }
        }
        store.current.activeParticipation(challengeId, userId)?.let { saveCountedChoices(it.id, savedPairs) }
        return updated
    }

    /**
     * Moves a participation to a changed time window. Relative: same start, new length.
     * Fixed: the new dates, but late joiners still start on the day they joined.
     */
    private fun Participation.rescheduled(old: Timing, new: Timing, now: Long): Participation {
        if (old == new) return this
        // null = joined before a fixed start, so the participant takes the (new) start date.
        val joinDay = if (old is Timing.Fixed && startDate <= old.startDate) null else startDate
        val window = when (new) {
            is Timing.Relative -> DateWindow(startDate, startDate.plus(new.durationDays - 1, DateTimeUnit.DAY))
            is Timing.Fixed -> {
                val start = maxOf(new.startDate, joinDay ?: new.startDate)
                if (start > new.endDate) return this
                DateWindow(start, new.endDate)
            }
            is Timing.Ongoing -> DateWindow(maxOf(new.startDate, startDate), ONGOING_END)
        }
        return copy(startDate = window.start, endDate = window.end, updatedAt = now)
    }

    /**
     * The day a run starts for someone joining on [today]. It goes back to the challenge's own start where
     * time tracked earlier can fill the days: a project for time tracking, and a fixed-date challenge with
     * a task that counts the participant's own time ([TaskTemplate.ownSources]), e.g. 24 days of code joined
     * on day 4.
     */
    private fun LocalState.joinDayOf(challenge: Challenge, today: LocalDate): LocalDate = when (val timing = challenge.timing) {
        is Timing.Ongoing -> if (challenge.trackingOnly) minOf(timing.startDate, today) else today
        is Timing.Fixed -> if (countsOwnTime(challenge.id)) minOf(timing.startDate, today) else today
        is Timing.Relative -> today
    }

    private fun LocalState.countsOwnTime(challengeId: String): Boolean = tasksOf(challengeId).any { it.ownSources && it.timed }

    /** Day 0 of new every-n-days rules: the fixed start, else the day the task is saved. */
    private fun Timing.recurrenceAnchor(): LocalDate = when (this) {
        is Timing.Fixed -> startDate
        is Timing.Ongoing -> startDate
        is Timing.Relative -> clock.today()
    }

    /**
     * Joins from today on, or from the challenge's start where earlier time can fill the days (see
     * [joinDayOf]). Returns the existing participation if already joined, or `null` if the challenge
     * doesn't exist or is over.
     */
    fun join(challengeId: String, userId: String): Participation? {
        val state = store.current
        state.activeParticipation(challengeId, userId)?.let { return it }
        val challenge = state.challenge(challengeId) ?: return null
        val window = challenge.timing.windowFor(state.joinDayOf(challenge, clock.today())) ?: return null
        val now = clock.nowMillis()
        val participation = Participation(
            id = newId(),
            challengeId = challengeId,
            userId = userId,
            startDate = window.start,
            endDate = window.end,
            joinedAt = now,
            updatedAt = now,
        )
        store.update { it.copy(participations = it.participations + participation).withLinkedTime(participation, now) }
        return participation
    }

    fun leave(challengeId: String, userId: String) {
        val participation = store.current.activeParticipation(challengeId, userId) ?: return
        val left = participation.copy(left = true, updatedAt = clock.nowMillis())
        store.update { state ->
            state.copy(participations = state.participations.map { if (it.id == left.id) left else it })
        }
    }

    /** Changes how missed work of [participationId] is carried over to later days. */
    fun setCatchUp(participationId: String, mode: CatchUpMode) {
        store.update { state ->
            state.copy(
                participations = state.participations.map {
                    if (it.id == participationId && !it.left) it.copy(catchUp = mode, updatedAt = clock.nowMillis()) else it
                },
            )
        }
    }

    /**
     * Sets [userId]'s own colour for a challenge, an index into the challenge palette; `null` = automatic.
     * It goes on all their runs of the challenge, so going back to automatic also clears older ones.
     */
    fun setColor(userId: String, challengeId: String, colorIndex: Int?) {
        store.update { state ->
            state.copy(
                participations = state.participations.map {
                    if (it.userId == userId && it.challengeId == challengeId) it.copy(colorIndex = colorIndex, updatedAt = clock.nowMillis()) else it
                },
            )
        }
    }

    /** Switches billing of [userId]'s time on a challenge on or off; the rates are kept either way. */
    fun setBillable(userId: String, challengeId: String, billable: Boolean) =
        updateOwnParticipations(userId, challengeId) { it.copy(billable = billable) }

    /**
     * Sets [userId]'s hourly rate for a challenge to [centsPerHour]. It applies from [from] on (`null` =
     * since always), so time before keeps its earlier rate: that's a raise. With [replaceAll] it becomes
     * the only rate, for all time. Setting a rate switches billing on. Returns `false` for a negative rate.
     */
    fun setRate(userId: String, challengeId: String, centsPerHour: Long, from: LocalDate?, replaceAll: Boolean = false): Boolean {
        if (centsPerHour < 0) return false
        updateOwnParticipations(userId, challengeId) {
            it.copy(billable = true, rates = Earnings.withRate(it.rates, centsPerHour, from, replaceAll))
        }
        return true
    }

    /** Removes [userId]'s rate of a challenge that starts on [from]. */
    fun removeRate(userId: String, challengeId: String, from: LocalDate?) =
        updateOwnParticipations(userId, challengeId) { it.copy(rates = Earnings.withoutRate(it.rates, from)) }

    /**
     * Bills a single time entry or not. Matching its challenge's setting, it follows that again.
     * Returns `false` if the entry doesn't exist or isn't [userId]'s.
     */
    fun setEntryBillable(userId: String, entryId: String, billable: Boolean): Boolean {
        val state = store.current
        val entry = state.timeEntries.find { it.id == entryId && !it.deleted && it.userId == userId } ?: return false
        val follows = state.participations.find { it.id == entry.participationId }?.billable ?: false
        val now = clock.nowMillis()
        store.update { current ->
            current.copy(
                timeEntries = current.timeEntries.map {
                    if (it.id == entryId) it.copy(billable = billable.takeIf { b -> b != follows }, updatedAt = now) else it
                },
            )
        }
        return true
    }

    /** Changes all of [userId]'s runs of a challenge, like their colour: billing belongs to the person, not one run. */
    private fun updateOwnParticipations(userId: String, challengeId: String, change: (Participation) -> Participation) {
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(
                participations = state.participations.map {
                    if (it.userId == userId && it.challengeId == challengeId) change(it).copy(updatedAt = now) else it
                },
            )
        }
    }

    /**
     * Renames a challenge, e.g. from a tracker entry. Only its creator may, also once it has ended.
     * Returns `false` if not allowed or [title] is blank.
     */
    fun renameChallenge(userId: String, challengeId: String, title: String): Boolean {
        val name = projectTaskName(title)
        if (name.isEmpty()) return false
        val old = store.current.challenge(challengeId)?.takeIf { it.creatorId == userId && !it.personal } ?: return false
        if (old.title == name) return true
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(challenges = state.challenges.map { if (it.id == challengeId) it.copy(title = name, updatedAt = now) else it })
        }
        return true
    }

    /**
     * Renames a task of a challenge [userId] created, also once it is done or the challenge has ended.
     * Returns `false` if not allowed, [title] is blank, or (in a tracking-only project, where the name is
     * what entries are found by) another task of the project already has that name.
     */
    fun renameTask(userId: String, taskId: String, title: String): Boolean {
        val name = projectTaskName(title)
        if (name.isEmpty()) return false
        val state = store.current
        val task = state.tasks.find { it.id == taskId && !it.deleted } ?: return false
        val challenge = state.challenge(task.challengeId)?.takeIf { it.creatorId == userId && !it.personal } ?: return false
        if (task.title == name) return true
        if (challenge.trackingOnly && state.tasksOf(challenge.id).any { it.id != taskId && it.title.equals(name, ignoreCase = true) }) return false
        val now = clock.nowMillis()
        store.update { current ->
            current.copy(tasks = current.tasks.map { if (it.id == taskId) it.copy(title = name, updatedAt = now) else it })
        }
        return true
    }

    /**
     * Switches a challenge off (or on again) in [userId]'s tracker: its tasks aren't offered for timing.
     * Its tracked time still counts everywhere. Applies to all their runs of the challenge, like [setColor].
     */
    fun setTrackerHidden(userId: String, challengeId: String, hidden: Boolean) {
        store.update { state ->
            state.copy(
                participations = state.participations.map {
                    if (it.userId == userId && it.challengeId == challengeId && it.trackerHidden != hidden) {
                        it.copy(trackerHidden = hidden, updatedAt = clock.nowMillis())
                    } else {
                        it
                    }
                },
            )
        }
    }

    /** Switches one task of a challenge off (or on again) in [userId]'s tracker, like [setTrackerHidden]. */
    fun setTaskHiddenInTracker(userId: String, challengeId: String, taskId: String, hidden: Boolean) {
        store.update { state ->
            if (state.tasks.none { it.id == taskId && it.challengeId == challengeId }) return@update state
            state.copy(
                participations = state.participations.map {
                    if (it.userId != userId || it.challengeId != challengeId) return@map it
                    val ids = if (hidden) it.hiddenTaskIds + taskId else it.hiddenTaskIds - taskId
                    if (ids == it.hiddenTaskIds) it else it.copy(hiddenTaskIds = ids, updatedAt = clock.nowMillis())
                },
            )
        }
    }

    /** Sets the participant's own reminders for one challenge. */
    fun setReminders(participationId: String, reminders: ReminderSettings) {
        val clean = reminders.normalized()
        store.update { state ->
            state.copy(
                participations = state.participations.map {
                    if (it.id == participationId && !it.left) it.copy(reminders = clean, updatedAt = clock.nowMillis()) else it
                },
            )
        }
    }

    /**
     * Leaves the current run and joins again with a fresh window from today, keeping the catch-up setting.
     * Returns the new participation, or `null` if the challenge can't be joined anymore (then nothing changes).
     */
    fun restart(challengeId: String, userId: String): Participation? {
        val old = store.current.activeParticipation(challengeId, userId) ?: return null
        val challenge = store.current.challenge(challengeId) ?: return null
        if (challenge.timing.windowFor(clock.today()) == null) return null
        leave(challengeId, userId)
        val fresh = join(challengeId, userId) ?: return null
        setCatchUp(fresh.id, old.catchUp)
        old.countedFrom.forEach { (taskId, sources) -> setCountedFrom(fresh.id, taskId, sources) }
        return store.current.participations.find { it.id == fresh.id }
    }

    /**
     * Chooses which of the participant's own other challenges ([CountedSources.challengeIds], all their
     * tasks) and single tasks count for [taskId], a task that allows it ([TaskTemplate.ownSources]).
     * Unknown ids and sources in the task's own challenge are dropped. The task's days of the run up to
     * today are filled in again from the new choice. A fixed-date run that started late moves back to the
     * challenge's start, so its earlier days fill in too. Returns `false` if the task doesn't allow it.
     */
    fun setCountedFrom(participationId: String, taskId: String, sources: CountedSources): Boolean {
        val state = store.current
        val participation = state.participations.find { it.id == participationId && !it.left } ?: return false
        state.taskOfParticipation(participation, taskId)?.takeIf { it.ownSources && it.timed } ?: return false
        val clean = state.cleanSources(sources, participation.challengeId)
        val now = clock.nowMillis()
        val fixedStart = (state.challenge(participation.challengeId)?.timing as? Timing.Fixed)?.startDate
        val updated = participation.copy(
            countedFrom = if (clean.isEmpty) participation.countedFrom - taskId else participation.countedFrom + (taskId to clean),
            startDate = if (!clean.isEmpty && fixedStart != null) minOf(fixedStart, participation.startDate) else participation.startDate,
            updatedAt = now,
        )
        val movedBack = updated.startDate != participation.startDate
        store.update { current ->
            val saved = current.copy(participations = current.participations.map { if (it.id == participationId) updated else it })
            // New days at the front: every task that takes time from elsewhere fills them in.
            if (movedBack) saved.withLinkedTime(updated, now).withCountedTime(updated, updated.countedFrom.keys, now)
            else saved.withCountedTime(updated, setOf(taskId), now)
        }
        return true
    }

    /** Ticks or unticks a task. Returns `false` if that day can't be edited (future, over, left). */
    fun setTaskDone(participationId: String, taskId: String, date: LocalDate, done: Boolean): Boolean =
        saveCompletion(participationId, date) {
            TaskCompletion(participationId, taskId, date, done, updatedAt = clock.nowMillis())
        }

    /**
     * Records how much of a measurable task was done on [date], replacing an earlier entry of that day.
     * Amounts count towards the challenge-wide goal, so a short day can be made up later.
     * Returns `false` if that day can't be edited.
     */
    fun logAmount(participationId: String, taskId: String, date: LocalDate, amount: Int): Boolean =
        saveCompletion(participationId, date) {
            val value = amount.coerceAtLeast(0)
            TaskCompletion(participationId, taskId, date, done = value > 0, updatedAt = clock.nowMillis(), amount = value)
        }

    private fun saveCompletion(participationId: String, date: LocalDate, build: () -> TaskCompletion): Boolean {
        val participation = store.current.participations.find { it.id == participationId } ?: return false
        if (!canEditDay(participation, date, clock.today())) return false

        val completion = build()
        store.update { state ->
            state.copy(completions = state.completions.filterNot { it.id == completion.id } + completion)
        }
        return true
    }

    /**
     * The task of a tracking-only project named [title], for tracking time on it: an existing task
     * whose name matches (ignoring case and extra spaces), switched on in the participant's tracker
     * again if needed, or a new task. Returns its id, or `null` if the participant can't track in the
     * project today, it isn't tracking-only (a new task would change a checklist) or [title] is blank.
     */
    fun taskForDescription(participationId: String, title: String): String? {
        if (projectTaskName(title).isEmpty()) return null
        val participation = store.current.participations.find { it.id == participationId } ?: return null
        val challenge = store.current.challenge(participation.challengeId)?.takeIf { it.trackingOnly } ?: return null
        if (!canEditDay(participation, clock.today(), clock.today())) return null
        var taskId: String? = null
        store.update { state ->
            val (updated, id) = state.withProjectTask(challenge.id, participation.userId, title, clock.nowMillis()) ?: return@update state
            taskId = id
            updated
        }
        return taskId
    }

    /**
     * Starts the timer of a task for [date]. Any task of the participation's challenge can be timed
     * (e.g. from the tracker); only [TaskTemplate.timed] ones turn the time into their logged amount.
     * A user has at most one running timer, so one running for another task is stopped (and saved)
     * first. Returns `false` if that day can't be edited or the task isn't part of the challenge.
     */
    fun startTimer(participationId: String, taskId: String, date: LocalDate): Boolean {
        // A task linked to one of another challenge is timed on that one, see [trackTargetOf].
        val target = store.current.trackTargetOf(participationId, taskId)
        if (target.taskId != taskId) return startTimer(target.participationId, target.taskId, date)
        val participation = store.current.participations.find { it.id == participationId } ?: return false
        if (!canEditDay(participation, date, clock.today())) return false
        if (store.current.taskOfParticipation(participation, taskId) == null) return false
        val now = clock.nowMillis()
        store.update { state ->
            val running = state.runningTimerOf(participation.userId)
            if (running?.participationId == participationId && running.taskTemplateId == taskId && running.date == date) {
                return@update state
            }
            val stopped = if (running != null) state.stopped(running, now) else state
            val timer = RunningTimer(participationId, taskId, date, now, userId = participation.userId)
            stopped.withRunningTimers(stopped.runningTimers + timer, now)
        }
        return true
    }

    /**
     * Starts a timer for no challenge, for what the user typed (e.g. "Emails"), on today. It creates
     * no task: the entry can be assigned to one later. Like [startTimer], any other running timer is
     * stopped first. Returns `false` if [description] is blank or the user is unknown.
     */
    fun startUnassignedTimer(userId: String, description: String): Boolean {
        val clean = description.trim().take(MAX_ENTRY_DESCRIPTION_LENGTH)
        if (clean.isEmpty() || store.current.account(userId) == null) return false
        val today = clock.today()
        val now = clock.nowMillis()
        store.update { state ->
            val running = state.runningTimerOf(userId)
            if (running != null && !running.isAssigned && running.description == clean && running.date == today) {
                return@update state
            }
            val stopped = if (running != null) state.stopped(running, now) else state
            val timer = RunningTimer(date = today, startedAt = now, userId = userId, description = clean)
            stopped.withRunningTimers(stopped.runningTimers + timer, now)
        }
        return true
    }

    /**
     * A time-tracking project named [title] for [userId], e.g. typed into the tracker's project search:
     * their own project of that name (ignoring case and extra spaces), switched on in the tracker again
     * if needed, or a new tracking-only challenge from today that they take part in. Its tasks come
     * from the descriptions tracked in it. `null` if [title] is blank or the user is unknown.
     */
    fun createProject(userId: String, title: String): Challenge? {
        val name = projectTaskName(title)
        if (name.isEmpty() || store.current.account(userId) == null) return null
        val state = store.current
        val existing = state.participations
            .filter { it.userId == userId && !it.left }
            .mapNotNull { p -> state.challenge(p.challengeId)?.takeIf { it.trackingOnly && projectTaskName(it.title).equals(name, ignoreCase = true) } }
            .firstOrNull()
        if (existing != null) {
            setTrackerHidden(userId, existing.id, hidden = false)
            return existing
        }
        val now = clock.nowMillis()
        val challenge = Challenge(
            id = newId(),
            creatorId = userId,
            title = name,
            description = "",
            topics = listOf("time tracking"),
            visibility = Visibility.LINK_ONLY,
            scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Ongoing(clock.today()),
            createdAt = now,
            updatedAt = now,
            notesEnabled = false,
            photosEnabled = false,
            trackingOnly = true,
        )
        store.update { it.copy(challenges = it.challenges + challenge) }
        join(challenge.id, userId)
        return challenge
    }

    /**
     * Changes what [userId]'s running timer runs for, keeping when it started: a task (both ids, with
     * the same checks as [startTimer]) or, with both `null`, time without a challenge described by
     * [description]. Returns `false` (and changes nothing) if no timer runs or the target doesn't fit.
     */
    fun retargetTimer(userId: String, participationId: String?, taskId: String?, description: String = ""): Boolean {
        val state = store.current
        val running = state.runningTimerOf(userId) ?: return false
        if ((participationId == null) != (taskId == null)) return false
        val updated = if (participationId != null && taskId != null) {
            val participation = state.participations.find { it.id == participationId && it.userId == userId } ?: return false
            if (!canEditDay(participation, running.date, clock.today())) return false
            if (state.taskOfParticipation(participation, taskId) == null) return false
            running.copy(participationId = participationId, taskTemplateId = taskId, description = "")
        } else {
            val clean = description.trim().take(MAX_ENTRY_DESCRIPTION_LENGTH)
            if (clean.isEmpty()) return false
            running.copy(participationId = null, taskTemplateId = null, description = clean)
        }
        if (updated == running) return true
        val now = clock.nowMillis()
        store.update { current ->
            current.withRunningTimers(current.runningTimers.map { if (it.userId == userId) updated else it }, now)
        }
        return true
    }

    /** Stops the user's running timer and saves the time as an entry of the day it was started for. */
    fun stopTimer(userId: String): TimeEntry? {
        val running = store.current.runningTimerOf(userId) ?: return null
        val now = clock.nowMillis()
        var entry: TimeEntry? = null
        store.update { state ->
            state.stopped(running, now).also { entry = it.timeEntries.lastOrNull() }
        }
        return entry
    }

    /** Adds time done without the timer. Returns `false` if that day can't be edited. */
    fun addManualMinutes(participationId: String, taskId: String, date: LocalDate, minutes: Int): Boolean {
        if (minutes <= 0) return false
        val target = store.current.trackTargetOf(participationId, taskId)
        if (target.taskId != taskId) return addManualMinutes(target.participationId, target.taskId, date, minutes)
        val participation = store.current.participations.find { it.id == participationId } ?: return false
        if (!canEditDay(participation, date, clock.today())) return false
        val now = clock.nowMillis()
        val entry = TimeEntry(
            id = newId(),
            participationId = participationId,
            taskTemplateId = taskId,
            date = date,
            startedAt = now,
            durationMillis = minutes * MILLIS_PER_MINUTE,
            manual = true,
            updatedAt = now,
            userId = participation.userId,
            // Just a length: when it was done isn't known.
            untimed = true,
        )
        store.update { it.copy(timeEntries = it.timeEntries + entry).withTimedAmount(participationId, taskId, date, now) }
        return true
    }

    /**
     * Changes a time entry of [userId]: its start, its length and, if given, the task, participation
     * and day it counts for, or its [description]. [unassign] takes it off its task ("No task"); giving
     * a task assigns an unassigned entry. The amounts of the old and the new task/day are both recomputed.
     * Returns the updated entry, or `null` if the input is invalid (see [timeEntryProblem]), the entry
     * isn't the user's or can't be edited (see [canEditTimeEntry]), the task isn't part of the (new)
     * challenge, or one of the days can't be edited.
     */
    fun updateTimeEntry(
        userId: String,
        entryId: String,
        startedAt: Long,
        durationMillis: Long,
        taskTemplateId: String? = null,
        participationId: String? = null,
        date: LocalDate? = null,
        unassign: Boolean = false,
        description: String? = null,
    ): TimeEntry? {
        val now = clock.nowMillis()
        if (timeEntryProblem(startedAt, durationMillis, now) != null) return null
        val state = store.current
        val today = clock.today()
        val old = state.timeEntries.find { it.id == entryId && !it.deleted } ?: return null
        if (!state.canEditTimeEntry(old, userId, today, now)) return null
        val newDate = date ?: old.date
        val target: Pair<Participation, String>? = when {
            unassign -> null
            participationId == null && taskTemplateId == null && !old.isAssigned -> null
            else -> {
                val newParticipation = state.participations
                    .find { it.id == (participationId ?: old.participationId) && it.userId == userId } ?: return null
                val newTaskId = taskTemplateId ?: old.taskTemplateId ?: return null
                if (!canEditDay(newParticipation, newDate, today)) return null
                // A kept task must still exist; a removed one may only stay if nothing else changes.
                val taskChanged = newTaskId != old.taskTemplateId || newParticipation.id != old.participationId
                if (taskChanged && state.taskOfParticipation(newParticipation, newTaskId) == null) return null
                newParticipation to newTaskId
            }
        }
        // Without a challenge, any day up to today will do.
        if (target == null && newDate > today) return null

        val updated = old.copy(
            participationId = target?.first?.id,
            taskTemplateId = target?.second,
            date = newDate,
            startedAt = startedAt,
            durationMillis = durationMillis,
            updatedAt = now,
            userId = userId,
            // With a task, the task's name is the description; only time without one keeps its own.
            // Taken off a task without a new text, it keeps the task's name, so it doesn't go nameless.
            description = when {
                target != null -> ""
                description != null -> description.trim().take(MAX_ENTRY_DESCRIPTION_LENGTH)
                else -> old.description.ifBlank {
                    state.tasks.find { it.id == old.taskTemplateId }?.title.orEmpty().take(MAX_ENTRY_DESCRIPTION_LENGTH)
                }
            },
            // Typed-in minutes get their place in the calendar once a real start or end is given;
            // only reassigning them keeps them without a time of day.
            untimed = !old.hasTimeOfDay && startedAt == old.startedAt && durationMillis == old.durationMillis,
            // Moved to another challenge, it follows that one's billing.
            billable = old.billable.takeIf { target?.first?.id == old.participationId },
        )
        store.update { current ->
            current.copy(timeEntries = current.timeEntries.map { if (it.id == entryId) updated else it })
                .withTimedAmount(old.participationId, old.taskTemplateId, old.date, now)
                .withTimedAmount(updated.participationId, updated.taskTemplateId, updated.date, now)
        }
        return updated
    }

    /**
     * Adds time done without the timer, from [startedAt] for [durationMillis], counting for [date]:
     * for a task of a challenge, or for none if [participationId] and [taskTemplateId] are `null`.
     * Returns the new entry, or `null` if the input is invalid (see [timeEntryProblem]; the length must
     * also be positive), the participation isn't the user's, the task isn't part of its challenge or
     * that day can't be edited.
     */
    fun addManualEntry(
        userId: String,
        participationId: String?,
        taskTemplateId: String?,
        date: LocalDate,
        startedAt: Long,
        durationMillis: Long,
        description: String = "",
    ): TimeEntry? {
        if (participationId != null && taskTemplateId != null) {
            val target = store.current.trackTargetOf(participationId, taskTemplateId)
            if (target.taskId != taskTemplateId) {
                return addManualEntry(userId, target.participationId, target.taskId, date, startedAt, durationMillis, description)
            }
        }
        val now = clock.nowMillis()
        if (durationMillis <= 0 || timeEntryProblem(startedAt, durationMillis, now) != null) return null
        if ((participationId == null) != (taskTemplateId == null)) return null
        if (participationId != null && taskTemplateId != null) {
            val participation = store.current.participations.find { it.id == participationId && it.userId == userId } ?: return null
            if (!canEditDay(participation, date, clock.today())) return null
            if (store.current.taskOfParticipation(participation, taskTemplateId) == null) return null
        } else if (store.current.account(userId) == null || date > clock.today()) {
            return null
        }
        val entry = TimeEntry(
            id = newId(),
            participationId = participationId,
            taskTemplateId = taskTemplateId,
            date = date,
            startedAt = startedAt,
            durationMillis = durationMillis,
            manual = true,
            updatedAt = now,
            userId = userId,
            // With a task, the task's name is the description; only time without one keeps its own.
            description = if (taskTemplateId != null) "" else description.trim().take(MAX_ENTRY_DESCRIPTION_LENGTH),
        )
        store.update { it.copy(timeEntries = it.timeEntries + entry).withTimedAmount(participationId, taskTemplateId, date, now) }
        return entry
    }

    /**
     * Removes a time entry, e.g. a timer that was left running by mistake. Any day can be cleaned up,
     * also of a challenge that has ended or was left; a timed task's logged minutes follow.
     */
    fun deleteTimeEntry(entryId: String): Boolean {
        val entry = store.current.timeEntries.find { it.id == entryId && !it.deleted } ?: return false
        if (entry.isAssigned && store.current.participations.none { it.id == entry.participationId }) return false
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(timeEntries = state.timeEntries.map { if (it.id == entryId) it.copy(deleted = true, updatedAt = now) else it })
                .withTimedAmount(entry.participationId, entry.taskTemplateId, entry.date, now)
        }
        return true
    }

    /** Turns [running] into a time entry, removes the timer and updates the day's amount. */
    private fun LocalState.stopped(running: RunningTimer, now: Long): LocalState {
        val entry = TimeEntry(
            id = newId(),
            participationId = running.participationId,
            taskTemplateId = running.taskTemplateId,
            date = running.date,
            startedAt = running.startedAt,
            durationMillis = (now - running.startedAt).coerceAtLeast(0),
            updatedAt = now,
            userId = running.userId,
            description = if (running.isAssigned) "" else running.description,
        )
        return copy(timeEntries = timeEntries + entry)
            .withRunningTimers(runningTimers - running, now)
            .withTimedAmount(running.participationId, running.taskTemplateId, running.date, now)
    }

    /**
     * Sets the day results of [participation]'s timed [taskIds] to the time that counts for them
     * ([countedMillis]), on the days of its run up to today, e.g. after the participant changed what
     * counts. Days whose result doesn't change are left alone; a day that no longer has any time is
     * unticked, since a timed task's result always follows its time.
     */
    private fun LocalState.withCountedTime(participation: Participation, taskIds: Collection<String>, now: Long): LocalState {
        if (taskIds.isEmpty()) return this
        val last = minOf(participation.endDate, clock.today())
        val existing = index.completionsByParticipation[participation.id].orEmpty().associateBy { it.id }
        val changed = taskIds
            .mapNotNull { id -> taskOfParticipation(participation, id)?.takeIf { it.timed } }
            .flatMap { task ->
                val byDate = countedEntriesByDate(participation, task.id)
                val dates = byDate.keys + existing.values.filter { it.taskTemplateId == task.id }.map { it.date }
                dates.filter { it >= participation.startDate && it <= last }.mapNotNull { date ->
                    val minutes = minutesOf(byDate[date].orEmpty().sumOf { it.durationMillis })
                    val old = existing[completionId(participation.id, task.id, date)]
                    if (old == null && minutes == 0) return@mapNotNull null
                    if (old != null && old.amount == minutes && old.done == minutes > 0) return@mapNotNull null
                    timedCompletion(participation.id, task.id, date, minutes, now)
                }
            }
        return withCompletions(changed)
    }

    /**
     * Fills in [participation]'s linked tasks ([TaskTemplate.linkedTaskId]) from the time already tracked
     * on their originals, on the days of its run up to today, e.g. for a challenge created after that time.
     */
    private fun LocalState.withLinkedTime(participation: Participation, now: Long): LocalState {
        val today = clock.today()
        val last = minOf(participation.endDate, today)
        val completions = tasksOf(participation.challengeId)
            .filter { it.linkedTaskId != null && !it.deleted }
            .flatMap { task ->
                val target = trackTargetOf(participation.id, task.id)
                if (target.taskId == task.id) return@flatMap emptyList()
                timeEntries
                    .filter { !it.deleted && it.participationId == target.participationId && it.taskTemplateId == target.taskId }
                    .filter { it.date >= participation.startDate && it.date <= last }
                    .groupBy { it.date }
                    .map { (date, entries) ->
                        val minutes = (entries.sumOf { it.durationMillis } / MILLIS_PER_MINUTE).toInt()
                        linkedCompletion(participation.id, task, date, minutes, now)
                    }
            }
        return withCompletions(completions)
    }

    /** Only the creator can delete. Deletion is soft so it can sync later. */
    fun delete(challengeId: String, userId: String): Boolean {
        val challenge = store.current.challenge(challengeId)?.takeIf { it.creatorId == userId && !it.personal } ?: return false
        val deleted = challenge.copy(deleted = true, updatedAt = clock.nowMillis())
        store.update { state ->
            state.copy(challenges = state.challenges.map { if (it.id == deleted.id) deleted else it })
        }
        return true
    }
}

/**
 * Sets a timed task's logged amount of that day to the whole minutes of its time entries, so progress
 * counts them. Other tasks keep their tick or amount: their time is only tracked. Unassigned time
 * (both ids `null`) counts for no task.
 */
internal fun LocalState.withTimedAmount(participationId: String?, taskId: String?, date: LocalDate, now: Long): LocalState =
    withCompletions(onlyChanged(timedResults(participationId, taskId, date, now)))

/**
 * Like [withTimedAmount] for many days at once, e.g. after a sync brought in time entries. All results
 * are worked out on this state and stored together, so it is as fast as one change.
 */
internal fun LocalState.withTimedAmounts(days: Collection<TimedDay>, now: Long): LocalState {
    if (days.isEmpty()) return this
    val results = days.flatMap { timedResults(it.participationId, it.taskId, it.date, now) }.distinctBy { it.id }
    return withCompletions(onlyChanged(results))
}

/** A task's day whose amount follows its time entries; see [withTimedAmounts]. */
internal data class TimedDay(val participationId: String, val taskId: String, val date: LocalDate)

/** The day results [withTimedAmount] stores, before leaving out the unchanged ones. */
private fun LocalState.timedResults(participationId: String?, taskId: String?, date: LocalDate, now: Long): List<TaskCompletion> {
    if (participationId == null || taskId == null) return emptyList()
    val minutes = minutesOf(timedMillis(participationId, taskId, date))
    val participation = index.participationsById[participationId]
    val own = if (tasks.find { it.id == taskId }?.timed == true) {
        // With the participant's own sources, their time counts too.
        val counted = participation?.let { minutesOf(countedMillis(it, taskId, date)) } ?: minutes
        listOf(timedCompletion(participationId, taskId, date, counted, now))
    } else {
        emptyList()
    }
    // Tasks of other challenges that count this task's time, on days inside their run.
    if (participation == null) return own
    val userId = participation.userId
    val linked = linkedTasksOf(taskId, userId)
        .filter { (p, _) -> date >= p.startDate && date <= p.endDate }
        .map { (p, task) -> linkedCompletion(p.id, task, date, minutes, now) }
    // Tasks whose participant chose this task or its challenge to count for them.
    val receivers = receiversOf(taskId, participation.challengeId, userId)
        .filter { (p, _) -> date >= p.startDate && date <= p.endDate }
        .map { (p, task) -> timedCompletion(p.id, task.id, date, minutesOf(countedMillis(p, task.id, date)), now) }
    return own + linked + receivers
}

/**
 * [results] without the ones already stored with the same amount and tick, so an unchanged day keeps
 * its `updatedAt` and isn't rewritten (like [withCountedTime]).
 */
private fun LocalState.onlyChanged(results: List<TaskCompletion>): List<TaskCompletion> = results.filter { new ->
    val old = index.completionsByParticipation[new.participationId]?.find { it.id == new.id }
    old == null || old.amount != new.amount || old.done != new.done
}

private fun minutesOf(millis: Long): Int = (millis / MILLIS_PER_MINUTE).toInt()

/** A timed task's result for a day with [minutes] of time: the minutes, ticked once there are any. */
private fun timedCompletion(participationId: String, taskId: String, date: LocalDate, minutes: Int, now: Long) =
    TaskCompletion(participationId, taskId, date, done = minutes > 0, updatedAt = now, amount = minutes)

/** A linked task's result for a day with [minutes] tracked on its original: the minutes, or a tick. */
private fun linkedCompletion(participationId: String, task: TaskTemplate, date: LocalDate, minutes: Int, now: Long) =
    TaskCompletion(participationId, task.id, date, done = minutes > 0, updatedAt = now, amount = if (task.timed) minutes else null)

private fun LocalState.withCompletions(new: List<TaskCompletion>): LocalState {
    if (new.isEmpty()) return this
    val ids = new.mapTo(HashSet()) { it.id }
    return copy(completions = completions.filterNot { it.id in ids } + new)
}

/**
 * [taskId] if a task of [challengeId] may be linked to it: an existing task of another challenge that
 * isn't linked itself (time is only ever saved on the original). Otherwise `null`.
 */
private fun LocalState.linkableTask(taskId: String?, challengeId: String): String? =
    taskId?.takeIf { id ->
        tasks.any { it.id == id && !it.deleted && it.challengeId != challengeId && it.linkedTaskId == null }
    }

/**
 * [sources] with only what can count for a task of [challengeId]: challenges and tasks that exist and
 * belong to another challenge.
 */
private fun LocalState.cleanSources(sources: CountedSources, challengeId: String) = CountedSources(
    challengeIds = sources.challengeIds.filterTo(HashSet()) { it != challengeId && challenge(it) != null },
    taskIds = sources.taskIds.filterTo(HashSet()) { id ->
        index.tasksById[id]?.let { !it.deleted && it.challengeId != challengeId } == true
    },
)

/** A not deleted task of [participation]'s challenge. */
private fun LocalState.taskOfParticipation(participation: Participation, taskId: String): TaskTemplate? =
    tasks.find { it.id == taskId && !it.deleted && it.challengeId == participation.challengeId }

/**
 * Why a time entry from [startedAt] lasting [durationMillis] can't be saved at [now], or `null` if it can:
 * the length must not be negative and the entry must not end in the future.
 */
fun timeEntryProblem(startedAt: Long, durationMillis: Long, now: Long): String? = when {
    durationMillis < 0 -> "The end must be after the start"
    startedAt + durationMillis > now -> "The end can't be in the future"
    else -> null
}
