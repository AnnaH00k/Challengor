@file:OptIn(kotlin.time.ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.HourlyRate
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.time.Instant

/** Picked Clockify files, read and compared with what is already stored; nothing is saved yet. */
data class ClockifyPreview(
    val parse: ClockifyParse,
    /** Entries that aren't stored yet. */
    val newEntries: Int,
    /** Entries imported before (or twice in the picked files); they are skipped. */
    val duplicates: Int,
    /** Projects of the picked files, each becoming (or already being) one challenge. */
    val projects: Int,
    val totalMillis: Long,
) {
    val isUsable: Boolean get() = newEntries > 0
}

sealed interface ClockifyImport {
    data class Imported(
        val entries: Int,
        val duplicates: Int,
        val newChallenges: Int,
        val updatedChallenges: Int,
        val badRows: Int,
        /** Picked files that weren't Clockify exports. */
        val badFiles: List<String>,
    ) : ClockifyImport

    /** Nothing changed, e.g. no Clockify export among the files or everything was imported before. */
    data class Nothing(val reasons: List<String>) : ClockifyImport
}

/**
 * Imports Clockify's detailed reports (PDF or CSV) as the user's own challenges: each Clockify project becomes
 * a challenge, each task (or, without one, each description) a task of it, and each entry a time entry
 * of that task. Nothing already stored is replaced.
 *
 * Ids are derived from the user and the names (compared ignoring case and extra spaces), so files
 * can be imported all at once or one month after the other: the same project always lands in the same
 * challenge, the same task in the same task, and an entry imported before is skipped.
 *
 * The challenges are tracking-only (see [Challenge.trackingOnly]): open-ended projects whose tasks are
 * picked in the tracker, never on Today or in the streak. A project with no time in the last
 * [TRACKER_INACTIVE_DAYS] days starts switched off in the tracker; later imports keep the user's switch.
 */
class ClockifyImporter(
    private val store: LocalStore,
    private val clock: AppClock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** [files] are Clockify detailed reports, each a PDF or a CSV export. */
    fun preview(files: List<ByteArray>, userId: String): ClockifyPreview {
        val parse = if (files.size > MAX_FILES) {
            ClockifyParse(emptyList(), 0, listOf("Pick at most $MAX_FILES files at once."))
        } else {
            parseClockifyFiles(files)
        }
        val plan = plan(parse.entries, userId, store.current)
        return ClockifyPreview(
            parse = parse,
            newEntries = plan.newEntries.size,
            duplicates = parse.entries.size - plan.newEntries.size,
            projects = plan.projects.size,
            totalMillis = plan.newEntries.sumOf { it.entry.durationMillis },
        )
    }

    fun import(preview: ClockifyPreview, userId: String): ClockifyImport {
        val parse = preview.parse
        if (store.current.account(userId) == null) return ClockifyImport.Nothing(listOf("Log in first."))
        if (parse.entries.size > MAX_ENTRIES) {
            return ClockifyImport.Nothing(listOf("That's more than $MAX_ENTRIES entries at once. Import fewer files."))
        }
        var result: ClockifyImport = ClockifyImport.Nothing(parse.badFiles.ifEmpty { listOf("There was nothing new to import.") })
        store.update { state ->
            val plan = plan(parse.entries, userId, state)
            if (plan.newEntries.isEmpty()) return@update state
            val written = write(plan, userId, state)
            result = ClockifyImport.Imported(
                entries = plan.newEntries.size,
                duplicates = parse.entries.size - plan.newEntries.size,
                newChallenges = written.newChallenges,
                updatedChallenges = written.updatedChallenges,
                badRows = parse.badRows,
                badFiles = parse.badFiles,
            )
            written.state
        }
        return result
    }

    /** Old "Project - Task" challenges of [userId] that can be merged into their projects (see [mergeSplitProjects]). */
    fun splitProjects(userId: String): List<Challenge> = store.current.clockifySplitProjects(userId)

    /** Whether to offer [mergeSplitProjects] on start: there is something to merge and it wasn't offered before. */
    fun shouldOfferMerge(userId: String): Boolean = !store.current.clockifyMergeAsked && splitProjects(userId).isNotEmpty()

    /** Remembers that the merge was offered, whatever the answer, so it isn't offered on start again. */
    fun markMergeOffered() {
        store.update { if (it.clockifyMergeAsked) it else it.copy(clockifyMergeAsked = true) }
    }

    /** Merges the old "Project - Task" challenges into their projects; returns how many were merged. */
    fun mergeSplitProjects(userId: String): Int {
        var merged = 0
        store.update { state ->
            merged = state.clockifySplitProjects(userId).size
            state.withClockifySplitProjectsMerged(userId, clock.nowMillis(), timeZone()).copy(clockifyMergeAsked = true)
        }
        return merged
    }

    /** An entry with the names it is grouped by and its stable id. */
    private class Keyed(val entry: ClockifyEntry, val projectKey: String, val taskKey: String, val id: String)

    private class Plan(
        /** Project key → entries of the picked files (new or not), for titles and date ranges. */
        val projects: Map<String, List<Keyed>>,
        val newEntries: List<Keyed>,
    )

    private fun plan(entries: List<ClockifyEntry>, userId: String, state: LocalState): Plan {
        val keyed = entries.map { entry ->
            val projectKey = nameKey(projectTitle(entry))
            val taskKey = nameKey(taskTitle(entry))
            val id = stableId(
                "e", userId, entry.date.toString(), entry.start.toString(), entry.durationMillis.toString(),
                // Was the entry's own description; always empty now, kept so ids of earlier imports stay the same.
                projectKey, taskKey, "",
            )
            Keyed(entry, projectKey, taskKey, id)
        }
        val stored = state.timeEntries.mapTo(HashSet()) { it.id }
        val newEntries = keyed.distinctBy { it.id }.filter { it.id !in stored }
        return Plan(keyed.groupBy { it.projectKey }, newEntries)
    }

    private class Written(val state: LocalState, val newChallenges: Int, val updatedChallenges: Int)

    private fun write(plan: Plan, userId: String, state: LocalState): Written {
        val now = clock.nowMillis()
        val today = clock.today()
        val zone = timeZone()
        val challenges = state.challenges.associateBy { it.id }.toMutableMap()
        val participations = state.participations.associateBy { it.id }.toMutableMap()
        val tasks = state.tasks.associateBy { it.id }.toMutableMap()
        val newTimeEntries = mutableListOf<TimeEntry>()
        var created = 0
        var updated = 0

        for ((projectKey, newOfProject) in plan.newEntries.groupBy { it.projectKey }) {
            val all = plan.projects.getValue(projectKey)
            val challengeId = stableId("c", userId, projectKey)
            val participationId = stableId("p", userId, projectKey)
            val old = challenges[challengeId]
            val oldParticipation = participations[participationId]

            // The window covers the entries stored before and the new ones.
            val storedDates = state.timeEntries.filter { it.participationId == participationId && !it.deleted }.map { it.date }
            val dates = storedDates + newOfProject.map { it.entry.date }
            val first = listOfNotNull(dates.min(), oldParticipation?.startDate).min()
            val last = dates.max()
            // Open-ended from the first entry; a timing the user picked since is left alone.
            val timing = when (val kept = old?.timing?.takeIf { !old.deleted }) {
                null, is Timing.Ongoing -> Timing.Ongoing(first)
                else -> kept
            }
            val start = if (timing is Timing.Ongoing) first else oldParticipation?.startDate ?: first
            val end = if (timing is Timing.Ongoing) ONGOING_END else oldParticipation?.endDate ?: last

            challenges[challengeId] = (old ?: Challenge(
                id = challengeId,
                creatorId = userId,
                title = mostCommon(all.map { projectTitle(it.entry) }).take(ImportLimits.MAX_TITLE_LENGTH),
                description = "Imported from Clockify.",
                topics = listOf("clockify"),
                visibility = Visibility.LINK_ONLY,
                scheduleMode = ScheduleMode.DAILY_REPEAT,
                timing = timing,
                createdAt = now,
                updatedAt = now,
                notesEnabled = false,
                photosEnabled = false,
                trackingOnly = true,
            )).copy(timing = timing, deleted = false, updatedAt = now)
            if (old == null || old.deleted) created++ else updated++

            val joined = (oldParticipation ?: Participation(
                id = participationId,
                challengeId = challengeId,
                userId = userId,
                startDate = start,
                endDate = end,
                joinedAt = now,
                updatedAt = now,
                trackerHidden = last.daysUntil(today) > TRACKER_INACTIVE_DAYS,
            )).copy(startDate = start, endDate = end, left = false, updatedAt = now)
            // Billing comes along only for a project without rates yet, so the user's own settings stay.
            val participation = if (joined.rates.isNotEmpty()) joined else {
                val rates = importedRates(all.map { it.entry })
                joined.copy(
                    billable = joined.billable || rates.isNotEmpty() || all.any { it.entry.billable == true },
                    rates = rates,
                )
            }
            participations[participationId] = participation

            val newIds = newOfProject.mapTo(HashSet()) { it.id }
            var position = tasks.values.count { it.challengeId == challengeId }
            for ((taskKey, ofTask) in all.groupBy { it.taskKey }) {
                val taskId = stableId("t", challengeId, taskKey)
                val existing = tasks[taskId]
                if (existing != null && !existing.deleted) continue
                if (ofTask.none { it.id in newIds }) continue
                tasks[taskId] = TaskTemplate(
                    id = taskId,
                    challengeId = challengeId,
                    dayIndex = null,
                    title = mostCommon(ofTask.map { taskTitle(it.entry) }).take(ImportLimits.MAX_TITLE_LENGTH),
                    position = existing?.position ?: position++,
                    updatedAt = now,
                )
            }

            newOfProject.mapTo(newTimeEntries) { keyed ->
                val entry = keyed.entry
                TimeEntry(
                    id = keyed.id,
                    participationId = participationId,
                    taskTemplateId = stableId("t", challengeId, keyed.taskKey),
                    date = entry.date,
                    startedAt = entry.startDateTime.toInstant(zone).toEpochMilliseconds(),
                    durationMillis = entry.durationMillis,
                    updatedAt = now,
                    userId = userId,
                    // Only set where Clockify differs from the project, so the entry follows it otherwise.
                    billable = entry.billable?.takeIf { it != participation.billable },
                )
            }
        }

        return Written(
            state = state.copy(
                challenges = challenges.values.toList(),
                participations = participations.values.toList(),
                tasks = tasks.values.toList(),
                timeEntries = state.timeEntries + newTimeEntries,
            ),
            newChallenges = created,
            updatedChallenges = updated,
        )
    }

    companion object {
        const val MAX_ENTRIES = 100_000
        const val MAX_FILES = 200
    }
}

/**
 * The hourly rates of a project's Clockify entries: each rate from the first day it was used, the
 * first one since always. So a raise made in Clockify keeps the old rate for earlier time.
 */
internal fun importedRates(entries: List<ClockifyEntry>): List<HourlyRate> {
    // One rate per day (the most used one), then a new period wherever it changes.
    val byDay = entries.filter { it.rateCents != null && it.billable != false }
        .groupBy { it.date }
        .entries.sortedBy { it.key }
        .map { (day, ofDay) -> day to mostCommon(ofDay.mapNotNull { it.rateCents }) }
    val rates = mutableListOf<HourlyRate>()
    for ((day, cents) in byDay) {
        if (rates.lastOrNull()?.centsPerHour != cents) rates += HourlyRate(if (rates.isEmpty()) null else day, cents)
    }
    return rates
}

private fun projectTitle(entry: ClockifyEntry): String = tidy(entry.project).ifEmpty { "No project" }

/**
 * The task an entry goes to: Clockify's task. Without one its description (in the tracker a description
 * is a task), else "General".
 */
private fun taskTitle(entry: ClockifyEntry): String =
    tidy(entry.task).ifEmpty { tidy(entry.description) }.ifEmpty { "General" }


private fun tidy(name: String): String = cleanText(name, 1000).replace(SPACES, " ").trim()

/** Names that only differ in case or spacing are the same project or task. */
private fun nameKey(name: String): String = tidy(name).lowercase()

/**
 * Challenges made by imports before the PDF's "Project - Task" line was split: one challenge per project
 * and task, titled like that line. Only those whose id proves they came from such a line.
 */
internal fun LocalState.clockifySplitProjects(userId: String): List<Challenge> = challenges.filter {
    !it.deleted && it.creatorId == userId && it.id.startsWith(CLOCKIFY_CHALLENGE_PREFIX) &&
        splitClockifyProject(it.title).second.isNotEmpty() &&
        it.id == stableId("c", userId, nameKey(it.title))
}

/**
 * Merges each of [clockifySplitProjects] into its project's challenge (made if needed), as the task named
 * after the part behind " - ". Their time moves along; entries get the ids the import gives them now, so
 * importing the same files again skips them. The old challenges, their tasks and participations are
 * soft-deleted. Linked tasks, calendar events and a running timer follow to the new task.
 */
internal fun LocalState.withClockifySplitProjectsMerged(userId: String, now: Long, zone: TimeZone): LocalState {
    val split = clockifySplitProjects(userId)
    if (split.isEmpty()) return this
    val challenges = challenges.associateBy { it.id }.toMutableMap()
    val participations = participations.associateBy { it.id }.toMutableMap()
    val tasks = tasks.associateBy { it.id }.toMutableMap()
    val entryIds = timeEntries.filter { !it.deleted }.mapTo(HashSet()) { it.id }
    val taskMoves = HashMap<String, String>()
    val participationMoves = HashMap<String, String>()
    val entryMoves = HashMap<String, String>() // old entry id → the id the import gives it now

    for (old in split) {
        val (project, task) = splitClockifyProject(old.title)
        val projectKey = nameKey(project)
        val targetId = stableId("c", userId, projectKey)
        val targetParticipationId = stableId("p", userId, projectKey)
        val oldParticipation = participations[stableId("p", userId, nameKey(old.title))]

        val target = challenges[targetId]
        challenges[targetId] = (target ?: old.copy(id = targetId, title = project.take(ImportLimits.MAX_TITLE_LENGTH), createdAt = now))
            .copy(deleted = false, updatedAt = now)
        challenges[old.id] = old.copy(deleted = true, updatedAt = now)

        if (oldParticipation != null) {
            val existing = participations[targetParticipationId]
            participations[targetParticipationId] = if (existing == null) {
                oldParticipation.copy(id = targetParticipationId, challengeId = targetId, hiddenTaskIds = emptySet(), updatedAt = now)
            } else {
                existing.copy(startDate = minOf(existing.startDate, oldParticipation.startDate), left = false, updatedAt = now)
            }
            participations[oldParticipation.id] = oldParticipation.copy(left = true, updatedAt = now)
            // An open-ended project starts on the first day of either.
            val merged = challenges.getValue(targetId)
            val timing = merged.timing
            if (timing is Timing.Ongoing) {
                challenges[targetId] = merged.copy(timing = Timing.Ongoing(participations.getValue(targetParticipationId).startDate))
            }
            participationMoves[oldParticipation.id] = targetParticipationId
        }

        val taskId = stableId("t", targetId, nameKey(task))
        val existingTask = tasks[taskId]
        if (existingTask == null || existingTask.deleted) {
            tasks[taskId] = TaskTemplate(
                id = taskId,
                challengeId = targetId,
                dayIndex = null,
                title = task.take(ImportLimits.MAX_TITLE_LENGTH),
                position = existingTask?.position ?: tasks.values.count { it.challengeId == targetId && !it.deleted },
                updatedAt = now,
            )
        }
        for (oldTask in tasks.values.filter { it.challengeId == old.id }) {
            if (!oldTask.deleted) tasks[oldTask.id] = oldTask.copy(deleted = true, updatedAt = now)
            taskMoves[oldTask.id] = taskId
        }

        // New ids for entries that still have the id of the old import.
        val oldProjectKey = nameKey(old.title)
        val oldTaskKeys = tasks.values.filter { it.challengeId == old.id }.associate { it.id to nameKey(it.title) }
        for (entry in timeEntries) {
            if (entry.deleted || entry.participationId != oldParticipation?.id) continue
            val oldTaskKey = oldTaskKeys[entry.taskTemplateId] ?: continue
            val start = Instant.fromEpochMilliseconds(entry.startedAt).toLocalDateTime(zone).time.toString()
            fun id(p: String, t: String) = stableId("e", userId, entry.date.toString(), start, entry.durationMillis.toString(), p, t, "")
            if (entry.id == id(oldProjectKey, oldTaskKey)) entryMoves[entry.id] = id(projectKey, nameKey(task))
        }
    }

    return copy(
        challenges = challenges.values.toList(),
        participations = participations.values.toList(),
        tasks = tasks.values.map { t ->
            val linked = t.linkedTaskId?.let(taskMoves::get)
            if (linked != null) t.copy(linkedTaskId = linked, updatedAt = now) else t
        },
        timeEntries = timeEntries.flatMap { entry ->
            val participationId = entry.participationId?.let(participationMoves::get) ?: return@flatMap listOf(entry)
            if (entry.deleted) return@flatMap listOf(entry)
            val newId = entryMoves[entry.id]
            // Already imported again with the fixed import: this copy would count the time twice.
            if (newId != null && newId != entry.id && newId in entryIds) return@flatMap listOf(entry.copy(deleted = true, updatedAt = now))
            val moved = entry.copy(
                participationId = participationId,
                taskTemplateId = entry.taskTemplateId?.let(taskMoves::get) ?: entry.taskTemplateId,
                updatedAt = now,
            )
            if (newId == null || newId == entry.id) return@flatMap listOf(moved)
            // A new id: the old entry stays soft-deleted, so a later sync can't bring it back as a second copy.
            listOf(entry.copy(deleted = true, updatedAt = now), moved.copy(id = newId))
        },
        calendarEvents = calendarEvents.map { event ->
            val link = event.link ?: return@map event
            val participationId = participationMoves[link.participationId] ?: return@map event
            event.copy(link = TaskLink(participationId, taskMoves[link.taskTemplateId] ?: link.taskTemplateId), updatedAt = now)
        },
    ).withRunningTimers(
        runningTimers.map { timer ->
            val participationId = timer.participationId?.let(participationMoves::get) ?: return@map timer
            timer.copy(participationId = participationId, taskTemplateId = timer.taskTemplateId?.let(taskMoves::get) ?: timer.taskTemplateId)
        },
        now,
    )
}

/** The spelling used most often, the first one on a tie. */
private fun <T> mostCommon(items: List<T>): T =
    items.groupingBy { it }.eachCount().maxBy { it.value }.key

/** A short id that is the same for the same parts, made only of characters [isSafeId] accepts. */
private fun stableId(kind: String, vararg parts: String): String = hashedId("clockify-$kind", *parts)
