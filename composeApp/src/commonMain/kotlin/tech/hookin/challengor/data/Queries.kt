package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.CatchUpPlan
import tech.hookin.challengor.domain.CatchUpPlanner
import tech.hookin.challengor.domain.ChallengeProgress
import tech.hookin.challengor.domain.Earnings
import tech.hookin.challengor.domain.ProgressCalculator
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.isActiveFrom
import tech.hookin.challengor.domain.normalizeTopic
import tech.hookin.challengor.domain.windowFor
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Visibility

// Read-only views on the local state. Pure functions, so ViewModels can map flows with them.

enum class ChallengeSort(val label: String) {
    NEWEST("Newest"),
    POPULAR("Most joined"),
    TITLE("A–Z"),
}

data class TopicCount(val topic: String, val count: Int)

fun LocalState.account(userId: String): LocalAccount? = accounts.find { it.id == userId }

/** Accounts that are profiles of their own: without the ones merged into another profile. */
fun LocalState.activeAccounts(): List<LocalAccount> = accounts.filter { it.mergedInto == null }

fun LocalState.challenge(id: String): Challenge? = index.challengesById[id]

/** The challenge a participation belongs to, if it still exists. */
fun LocalState.challengeOfParticipation(participationId: String): Challenge? =
    index.participationsById[participationId]?.let { challenge(it.challengeId) }

fun LocalState.tasksOf(challengeId: String): List<TaskTemplate> = index.tasksByChallenge[challengeId].orEmpty()

/** The user's current (not left) participation in a challenge. */
fun LocalState.activeParticipation(challengeId: String, userId: String): Participation? =
    participations
        .filter { it.challengeId == challengeId && it.userId == userId && !it.left }
        .maxByOrNull { it.joinedAt }

/**
 * The most recent participation per challenge of a user, including ones they left.
 * The hidden personal challenge isn't one of them.
 */
fun LocalState.latestParticipationsOf(userId: String): List<Participation> =
    participations
        .filter { it.userId == userId && challenge(it.challengeId)?.personal == false }
        .groupBy { it.challengeId }
        .map { (_, entries) -> entries.maxBy { it.joinedAt } }

fun LocalState.participantCount(challengeId: String): Int =
    participations.filter { it.challengeId == challengeId && !it.left }.distinctBy { it.userId }.size

fun LocalState.progressOf(participation: Participation, today: LocalDate): ChallengeProgress? {
    val challenge = challenge(participation.challengeId) ?: return null
    return ProgressCalculator.calculate(
        challenge = challenge,
        templates = tasksOf(challenge.id),
        participation = participation,
        completions = index.completionsByParticipation[participation.id].orEmpty(),
        today = today,
    )
}

/** What of earlier days comes back on [today], following the participation's catch-up setting. */
fun LocalState.catchUpPlanOf(participation: Participation, today: LocalDate): CatchUpPlan {
    val challenge = challenge(participation.challengeId) ?: return CatchUpPlan.NONE
    return CatchUpPlanner.plan(
        challenge = challenge,
        templates = tasksOf(challenge.id),
        participation = participation,
        completions = index.completionsByParticipation[participation.id].orEmpty(),
        today = today,
    )
}


/** Whether someone could join today (fixed-date challenges close after their end date). */
fun Challenge.isOpenToJoin(today: LocalDate): Boolean = timing.windowFor(today) != null

fun LocalState.publicChallenges(): List<Challenge> =
    challenges.filter { !it.deleted && !it.personal && it.visibility == Visibility.PUBLIC }

/**
 * Public challenges matching [query] (title, description or topic) and, if set, exactly [topic].
 */
fun LocalState.searchChallenges(query: String, topic: String?, sort: ChallengeSort): List<Challenge> {
    val text = query.trim()
    val matches = publicChallenges()
        .filter { topic == null || topic in it.topics }
        .filter { challenge ->
            text.isEmpty() ||
                challenge.title.contains(text, ignoreCase = true) ||
                challenge.description.contains(text, ignoreCase = true) ||
                challenge.topics.any { it.contains(normalizeTopic(text)) }
        }
    return when (sort) {
        ChallengeSort.NEWEST -> matches.sortedByDescending { it.createdAt }
        ChallengeSort.POPULAR -> matches.sortedWith(
            compareByDescending<Challenge> { participantCount(it.id) }.thenByDescending { it.createdAt },
        )
        ChallengeSort.TITLE -> matches.sortedBy { it.title.lowercase() }
    }
}

/** Topics of public challenges, most used first. */
fun LocalState.topicCounts(): List<TopicCount> =
    publicChallenges()
        .flatMap { it.topics }
        .groupingBy { it }
        .eachCount()
        .map { (topic, count) -> TopicCount(topic, count) }
        .sortedWith(compareByDescending<TopicCount> { it.count }.thenBy { it.topic })

fun LocalState.searchUsers(query: String): List<LocalAccount> {
    val text = query.trim()
    return accounts
        .filter { text.isEmpty() || it.name.contains(text, ignoreCase = true) }
        .sortedBy { it.name.lowercase() }
}

/** Challenges a user created that [viewerId] may see: all of them for the creator, else only public ones. */
fun LocalState.createdBy(userId: String, viewerId: String?): List<Challenge> =
    challenges
        .filter { it.creatorId == userId && !it.deleted && !it.personal }
        .filter { userId == viewerId || it.visibility == Visibility.PUBLIC }
        .sortedByDescending { it.createdAt }

/** The hidden challenge holding [userId]'s own everyday tasks, if they added any yet. */
fun LocalState.personalChallengeOf(userId: String): Challenge? =
    challenges.find { it.personal && it.creatorId == userId && !it.deleted }

/** [userId]'s participation in their personal challenge, if it exists. */
fun LocalState.personalParticipationOf(userId: String): Participation? =
    personalChallengeOf(userId)?.let { activeParticipation(it.id, userId) }

/** [userId]'s everyday tasks that still count on [today] or later, in display order. */
fun LocalState.personalTasksOf(userId: String, today: LocalDate): List<TaskTemplate> {
    val challenge = personalChallengeOf(userId) ?: return emptyList()
    return tasksOf(challenge.id).filter { it.isActiveFrom(today) }.sortedBy { it.position }
}

/** The running timer of a user, if any: for a task of a challenge or for no challenge. */
fun LocalState.runningTimerOf(userId: String): RunningTimer? =
    runningTimers.firstOrNull { it.userId == userId }

/** Non-deleted time entries of [userId], assigned to a task or not, in stored order. */
fun LocalState.timeEntriesOfUser(userId: String): List<TimeEntry> = index.entriesByUser[userId].orEmpty()

/** Ids of the tasks [userId] tracked time on since [since] (inclusive), e.g. to offer recently used tasks first. */
fun LocalState.recentlyTrackedTaskIds(userId: String, since: LocalDate): Set<String> =
    timeEntriesOfUser(userId).mapNotNullTo(HashSet()) { entry -> entry.taskTemplateId?.takeIf { entry.date >= since } }

/**
 * Whether [userId] may still change or delete [entry] on [today] at [now]. An entry of a task follows
 * the day rules of its participation ([canEditDay]); one without a task only has to be the user's own
 * and must not end in the future.
 */
fun LocalState.canEditTimeEntry(entry: TimeEntry, userId: String, today: LocalDate, now: Long): Boolean {
    if (entry.deleted) return false
    if (!entry.isAssigned) return entry.userId == userId && entry.startedAt + entry.durationMillis <= now
    val participation = index.participationsById[entry.participationId]?.takeIf { it.userId == userId } ?: return false
    return canEditDay(participation, entry.date, today)
}

/**
 * Whether [userId] may delete [entry] at [now]: any finished entry of their own, also of a challenge
 * that has ended or that they left (unlike [canEditTimeEntry], which follows the day rules).
 */
fun LocalState.canDeleteTimeEntry(entry: TimeEntry, userId: String, now: Long): Boolean {
    if (entry.deleted || entry.startedAt + entry.durationMillis > now) return false
    if (!entry.isAssigned) return entry.userId == userId
    return index.participationsById[entry.participationId]?.userId == userId
}

/** Non-deleted time entries of one task on one day, oldest first. */
fun LocalState.timeEntriesOf(participationId: String, taskId: String, date: LocalDate): List<TimeEntry> =
    timeEntries
        .filter { !it.deleted && it.participationId == participationId && it.taskTemplateId == taskId && it.date == date }
        .sortedBy { it.startedAt }

fun LocalState.timedMillis(participationId: String, taskId: String, date: LocalDate): Long =
    timeEntriesOf(participationId, taskId, date).sumOf { it.durationMillis }

/** Where time on [taskId] of [participationId] is tracked: (participation id, task id). */
data class TrackTarget(val participationId: String, val taskId: String)

/**
 * Where time of [taskId] in [participationId] is saved. For a task linked to a task of another
 * challenge ([TaskTemplate.linkedTaskId]) that is the original, in the same user's active participation
 * there; otherwise (also when the user isn't in that challenge) the task itself.
 */
fun LocalState.trackTargetOf(participationId: String, taskId: String): TrackTarget {
    val own = TrackTarget(participationId, taskId)
    val task = tasks.find { it.id == taskId && !it.deleted } ?: return own
    val original = task.linkedTaskId?.let { id -> tasks.find { it.id == id && !it.deleted } } ?: return own
    val userId = index.participationsById[participationId]?.userId ?: return own
    val source = activeParticipation(original.challengeId, userId) ?: return own
    return TrackTarget(source.id, original.id)
}

/**
 * The tasks linked to [taskId] (tasks of other challenges counting its time) together with [userId]'s
 * active participation in their challenge, for those the user takes part in.
 */
fun LocalState.linkedTasksOf(taskId: String, userId: String): List<Pair<Participation, TaskTemplate>> =
    tasks
        .filter { it.linkedTaskId == taskId && !it.deleted && challenge(it.challengeId)?.deleted == false }
        .mapNotNull { task -> activeParticipation(task.challengeId, userId)?.let { it to task } }

/** A task that is still there and counts time from what each participant chooses. */
private val TaskTemplate.countsOwnSources: Boolean get() = !deleted && ownSources && timed

/**
 * What [participation] chose to count for [taskId] ([Participation.countedFrom]); empty unless the task
 * still allows it ([TaskTemplate.ownSources]) and is timed.
 */
fun LocalState.countedSourcesOf(participation: Participation, taskId: String): CountedSources {
    val sources = participation.countedFrom[taskId] ?: return CountedSources()
    return if (index.tasksById[taskId]?.countsOwnSources == true) sources else CountedSources()
}

/**
 * The time entries that count for [taskId] of [participation] on [date]: its own entries plus the user's
 * entries of that day on the tasks or challenges they chose ([countedSourcesOf]). Each entry once, oldest
 * first. Sources in the task's own challenge are left out, and only entries tracked there count, not what
 * those tasks count from elsewhere, so choices can never go round in a loop.
 */
fun LocalState.countedEntries(participation: Participation, taskId: String, date: LocalDate): List<TimeEntry> {
    val sources = countedSourcesOf(participation, taskId)
    if (sources.isEmpty) return timeEntriesOf(participation.id, taskId, date)
    return countedEntriesWhere(participation, taskId, sources) { it == date }
}

/** [countedEntries] of all days, by day: for filling in past days after the choice changed. */
fun LocalState.countedEntriesByDate(participation: Participation, taskId: String): Map<LocalDate, List<TimeEntry>> =
    countedEntriesWhere(participation, taskId, countedSourcesOf(participation, taskId)) { true }.groupBy { it.date }

private fun LocalState.countedEntriesWhere(
    participation: Participation,
    taskId: String,
    sources: CountedSources,
    onDate: (LocalDate) -> Boolean,
): List<TimeEntry> {
    val own = timeEntries.filter {
        !it.deleted && it.participationId == participation.id && it.taskTemplateId == taskId && onDate(it.date)
    }
    val fromSources = if (sources.isEmpty) emptyList() else timeEntriesOfUser(participation.userId).filter { entry ->
        val source = entry.participationId?.let { index.participationsById[it] } ?: return@filter false
        onDate(entry.date) &&
            source.challengeId != participation.challengeId &&
            (entry.taskTemplateId in sources.taskIds || source.challengeId in sources.challengeIds)
    }
    return (own + fromSources).distinctBy { it.id }.sortedBy { it.startedAt }
}

/** Total of [countedEntries]: the time that fills [taskId]'s day result. */
fun LocalState.countedMillis(participation: Participation, taskId: String, date: LocalDate): Long =
    countedEntries(participation, taskId, date).sumOf { it.durationMillis }

/**
 * The tasks that count time tracked on [taskId] (of challenge [challengeId]) through [userId]'s own
 * choice ([Participation.countedFrom]), with the user's active participation in their challenge.
 */
fun LocalState.receiversOf(taskId: String, challengeId: String, userId: String): List<Pair<Participation, TaskTemplate>> =
    participations
        .filter { it.userId == userId && !it.left && it.countedFrom.isNotEmpty() && it.challengeId != challengeId }
        .filter { challenge(it.challengeId)?.deleted == false }
        .flatMap { participation ->
            participation.countedFrom
                .filterValues { taskId in it.taskIds || challengeId in it.challengeIds }
                .keys
                .mapNotNull { id -> index.tasksById[id]?.takeIf { it.countsOwnSources && it.challengeId == participation.challengeId } }
                .map { participation to it }
        }

/** Non-deleted diary notes of a participation, oldest day first. */
fun LocalState.notesOf(participationId: String): List<DayNote> =
    notes.filter { it.participationId == participationId && !it.deleted }.sortedBy { it.date }

fun LocalState.noteOf(participationId: String, date: LocalDate): DayNote? =
    notes.find { it.participationId == participationId && it.date == date && !it.deleted }

/**
 * Photos of a participation that can be shown (not deleted, a file on this device), oldest first.
 * A photo whose preview media sync has brought but not yet the full image counts too.
 */
fun LocalState.photosOf(participationId: String): List<ProgressPhoto> =
    photos.filter { it.participationId == participationId && !it.deleted && (it.localFile != null || it.thumbnailFile != null) }
        .sortedBy { it.createdAt }

fun LocalState.photosOf(participationId: String, date: LocalDate): List<ProgressPhoto> =
    photosOf(participationId).filter { it.date == date }

/** The newest photo of a participation, used as its cover on the profile. */
fun LocalState.coverPhotoOf(participationId: String): ProgressPhoto? = photosOf(participationId).lastOrNull()

/**
 * Whether a time entry is billed, for its "Billable" switch; `null` if there's nothing to switch: the
 * entry is gone or its challenge isn't billed (and the entry isn't billable on its own either).
 */
fun LocalState.entryBillable(entryId: String): Boolean? {
    val entry = timeEntries.find { it.id == entryId && !it.deleted } ?: return null
    val participation = participations.find { it.id == entry.participationId } ?: return null
    if (!participation.billable && entry.billable != true) return null
    return Earnings.isBillable(entry, participation)
}
