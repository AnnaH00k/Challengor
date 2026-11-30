@file:OptIn(kotlin.time.ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.kotlincrypto.hash.sha2.SHA256
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility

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
 * Imports Clockify's detailed CSV exports as the user's own challenges: each Clockify project becomes
 * a challenge, each task (or, without one, each description) a task of it, and each entry a time entry
 * of that task. Nothing already stored is replaced.
 *
 * Ids are derived from the user and the names (compared ignoring case and extra spaces), so files
 * can be imported all at once or one month after the other: the same project always lands in the same
 * challenge, the same task in the same task, and an entry imported before is skipped.
 *
 * The imported tasks are a record, not a to-do: they are never due, so years of history don't
 * turn into missed days for the streak or clutter Today. A project worked on in the last
 * [ACTIVE_DAYS] days stays open-ended (new tasks can be added to keep tracking); older ones end on their last day.
 */
class ClockifyImporter(
    private val store: LocalStore,
    private val clock: AppClock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    fun preview(files: List<String>, userId: String): ClockifyPreview {
        val parse = if (files.size > MAX_FILES) {
            ClockifyParse(emptyList(), 0, listOf("Pick at most $MAX_FILES files at once."))
        } else {
            parseClockifyCsv(files)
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
                projectKey, taskKey, nameKey(entryDescription(entry)),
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
            val active = last.daysUntil(today) <= ACTIVE_DAYS || old?.timing is Timing.Ongoing
            val end = if (active) ONGOING_END else maxOf(last, oldParticipation?.endDate?.takeIf { it != ONGOING_END } ?: last)
            val timing = if (active) Timing.Ongoing(first) else Timing.Fixed(first, end)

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
            )).copy(timing = timing, deleted = false, updatedAt = now)
            if (old == null || old.deleted) created++ else updated++

            participations[participationId] = (oldParticipation ?: Participation(
                id = participationId,
                challengeId = challengeId,
                userId = userId,
                startDate = first,
                endDate = end,
                joinedAt = now,
                updatedAt = now,
            )).copy(startDate = first, endDate = end, left = false, updatedAt = now)

            val newIds = newOfProject.mapTo(HashSet()) { it.id }
            var position = tasks.values.count { it.challengeId == challengeId }
            for ((taskKey, ofTask) in all.groupBy { it.taskKey }) {
                val taskId = stableId("t", challengeId, taskKey)
                val existing = tasks[taskId]
                if (existing != null && !existing.deleted) continue
                if (ofTask.none { it.id in newIds }) continue
                val from = ofTask.minOf { it.entry.date }
                tasks[taskId] = TaskTemplate(
                    id = taskId,
                    challengeId = challengeId,
                    dayIndex = null,
                    title = mostCommon(ofTask.map { taskTitle(it.entry) }).take(ImportLimits.MAX_TITLE_LENGTH),
                    position = existing?.position ?: position++,
                    updatedAt = now,
                    activeFrom = from,
                    // Ends the day before it starts: a record of tracked time that is never due.
                    activeUntil = from.minus(1, DateTimeUnit.DAY),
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
                    description = entryDescription(entry),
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
        /** A project with entries this recently stays open-ended. */
        const val ACTIVE_DAYS = 60
        const val MAX_ENTRIES = 100_000
        const val MAX_FILES = 200
    }
}

private fun projectTitle(entry: ClockifyEntry): String = tidy(entry.project).ifEmpty { "No project" }

/** Clockify's task if the workspace uses them, else the description. */
private fun taskTitle(entry: ClockifyEntry): String =
    tidy(entry.task).ifEmpty { tidy(entry.description) }.ifEmpty { "General" }

/** The description is kept on the entry only when it isn't already the task's title. */
private fun entryDescription(entry: ClockifyEntry): String =
    if (tidy(entry.task).isEmpty()) "" else tidy(entry.description).take(MAX_ENTRY_DESCRIPTION_LENGTH)

private val SPACES = Regex("""\s+""")

private fun tidy(name: String): String = cleanText(name, 1000).replace(SPACES, " ").trim()

/** Names that only differ in case or spacing are the same project or task. */
private fun nameKey(name: String): String = tidy(name).lowercase()

/** The spelling used most often, the first one on a tie. */
private fun mostCommon(names: List<String>): String =
    names.groupingBy { it }.eachCount().maxBy { it.value }.key

/** A short id that is the same for the same parts, made only of characters [isSafeId] accepts. */
private fun stableId(kind: String, vararg parts: String): String {
    val digest = SHA256().digest(parts.joinToString("\u0000").encodeToByteArray())
    return "clockify-$kind-" + digest.take(16).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
