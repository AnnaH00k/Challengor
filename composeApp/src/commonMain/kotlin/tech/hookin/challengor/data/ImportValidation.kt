@file:OptIn(kotlin.time.ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH
import tech.hookin.challengor.model.MAX_EVENT_NOTES_LENGTH
import tech.hookin.challengor.model.MAX_EVENT_REMINDER_MINUTES
import tech.hookin.challengor.model.MAX_EVENT_TITLE_LENGTH
import tech.hookin.challengor.model.MAX_NOTE_LENGTH
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.MAX_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.data.sync.MediaKeys
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.WORK_LAPSE_START_INTERVAL_MS
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.model.clampTimelapseFps
import tech.hookin.challengor.domain.validate
import tech.hookin.challengor.domain.window

/** What kind of Challengor file a text is, judged only by its top-level `format` field. */
enum class FileKind { CHALLENGE, BACKUP, UNKNOWN }

/** The header every Challengor file starts with. */
internal data class FileHeader(val kind: FileKind, val version: Int?)

/** Reads only `format` and `version`, without decoding the rest. Never throws. */
internal fun readHeader(text: String): FileHeader {
    val obj = runCatching { AppJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
        ?: return FileHeader(FileKind.UNKNOWN, null)
    val format = (obj["format"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    val version = (obj["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    val kind = when (format) {
        ChallengeFile.FORMAT -> FileKind.CHALLENGE
        BackupFile.FORMAT -> FileKind.BACKUP
        else -> FileKind.UNKNOWN
    }
    return FileHeader(kind, version)
}

/** Upper bounds for imported files. Generous for real use, small enough to keep a crafted file harmless. */
object ImportLimits {
    const val MAX_CHALLENGE_FILE_CHARS = 512 * 1024
    const val MAX_BACKUP_FILE_CHARS = 20 * 1024 * 1024

    /** Bytes; checked before a picked file is read at all. */
    const val MAX_FILE_BYTES = MAX_BACKUP_FILE_CHARS.toLong() * 2

    const val MAX_ID_LENGTH = 128
    const val MAX_NAME_LENGTH = 80
    const val MAX_TITLE_LENGTH = 120
    const val MAX_DESCRIPTION_LENGTH = 4000
    const val MAX_TOPICS = 20
    const val MAX_TOPIC_LENGTH = 40
    const val MAX_UNIT_LENGTH = 20
    const val MAX_TASKS_PER_CHALLENGE = 2000

    const val MAX_ACCOUNTS = 500
    const val MAX_CHALLENGES = 5_000
    const val MAX_TASKS = 100_000
    const val MAX_PARTICIPATIONS = 10_000
    const val MAX_COMPLETIONS = 1_000_000
    const val MAX_TIME_ENTRIES = 500_000
    const val MAX_NOTES = 200_000
    const val MAX_PHOTOS = 100_000
    const val MAX_TIMELAPSES = 10_000
    const val MAX_FREEZE_ENTRIES = 10_000
    const val MAX_WORK_TIMELAPSES = 10_000
    const val MAX_CALENDAR_EVENTS = 100_000

    /** Timer change times ([LocalState.timerUpdatedAt]): at most one per account. */
    const val MAX_TIMER_STAMPS = MAX_ACCOUNTS
}

private val SAFE_ID = Regex("^[A-Za-z0-9_:.-]{1,${ImportLimits.MAX_ID_LENGTH}}$")

/** Ids must be short and made of plain characters, so they can never smuggle in paths or markup. */
internal fun isSafeId(id: String): Boolean = SAFE_ID.matches(id)

/** Drops control characters (keeps line breaks and tabs) and caps the length. */
internal fun cleanText(text: String, maxLength: Int): String =
    text.filter { it == '\n' || it == '\t' || !it.isISOControl() }.take(maxLength)

internal fun Challenge.cleaned(): Challenge = copy(
    title = cleanText(title, ImportLimits.MAX_TITLE_LENGTH).trim().ifEmpty { "Untitled challenge" },
    description = cleanText(description, ImportLimits.MAX_DESCRIPTION_LENGTH),
    topics = topics.map { cleanText(it, ImportLimits.MAX_TOPIC_LENGTH).trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(ImportLimits.MAX_TOPICS),
)

internal fun TaskTemplate.cleaned(): TaskTemplate = copy(
    title = cleanText(title, ImportLimits.MAX_TITLE_LENGTH).trim(),
    unit = unit?.let { cleanText(it, ImportLimits.MAX_UNIT_LENGTH).trim() },
    target = target?.coerceIn(1, 10_000_000),
    // A broken rule falls back to every day rather than hiding the task.
    recurrence = recurrence?.takeIf { it.validate() == null },
    // Only a timed task that isn't linked can count time from the participants' own choices.
    ownSources = ownSources && timed && linkedTaskId == null,
)

/** Problems that make a challenge itself unusable. */
internal fun Challenge.problems(): List<String> = buildList {
    if (!isSafeId(id)) add("The challenge id is not valid.")
    if (!isSafeId(creatorId)) add("The creator id is not valid.")
}

/** Result of [sanitizeBackupState]: the cleaned state and how many entries were dropped. */
internal data class SanitizedState(val state: LocalState, val skipped: Int)

/**
 * Makes an imported backup safe to adopt as this device's state:
 * - roles are recomputed with [roleFor] instead of trusted from the file;
 * - entries with unsafe ids or photo file names, and entries pointing at missing parents, are dropped;
 * - texts are cleaned and capped, at most [MAX_PHOTOS_PER_DAY] photos per day and one timer per user stay;
 * - change times can't be negative; timer change times are kept only for accounts from the file;
 * - [LocalState.currentUserId] must point at an account from the file;
 * - [LocalAccount.mergedInto] must point at an account from the file, straight at the final one, without
 *   cycles; records of merged accounts move to that account (see [withMergedAccountsResolved]).
 *
 * Returns `null` (with [reasons]) when the backup is too big to be a real one.
 */
internal fun sanitizeBackupState(
    state: LocalState,
    roleFor: (email: String) -> Role,
    reasons: MutableList<String>,
): SanitizedState? {
    with(ImportLimits) {
        fun check(size: Int, max: Int, what: String) {
            if (size > max) reasons += "The backup has too many $what ($size, at most $max)."
        }
        check(state.accounts.size, MAX_ACCOUNTS, "accounts")
        check(state.challenges.size, MAX_CHALLENGES, "challenges")
        check(state.tasks.size, MAX_TASKS, "tasks")
        check(state.participations.size, MAX_PARTICIPATIONS, "participations")
        check(state.completions.size, MAX_COMPLETIONS, "completed tasks")
        check(state.timeEntries.size, MAX_TIME_ENTRIES, "time entries")
        check(state.notes.size, MAX_NOTES, "diary notes")
        check(state.photos.size, MAX_PHOTOS, "photos")
        check(state.timelapses.size, MAX_TIMELAPSES, "collage videos")
        check(state.streakFreezes.size, MAX_FREEZE_ENTRIES, "streak freezes")
        check(state.workTimelapses.size, MAX_WORK_TIMELAPSES, "work timelapses")
        check(state.calendarEvents.size, MAX_CALENDAR_EVENTS, "calendar events")
        check(state.timerUpdatedAt.size, MAX_TIMER_STAMPS, "timer change times")
    }
    if (reasons.isNotEmpty()) return null

    var skipped = 0
    fun <T> List<T>.keep(predicate: (T) -> Boolean): List<T> = filter(predicate).also { skipped += size - it.size }

    val accounts = state.accounts
        .keep { isSafeId(it.id) }
        .distinctBy { it.id }
        .map { account ->
            account.copy(
                name = cleanText(account.name, ImportLimits.MAX_NAME_LENGTH).trim().ifEmpty { "Unknown" },
                email = cleanText(account.email, 254).trim(),
                role = roleFor(account.email),
                avatar = account.avatar?.takeIf { it.isSafe() }?.let { it.copy(remoteKey = MediaKeys.cleaned(it.remoteKey)) },
                updatedAt = account.updatedAt.coerceAtLeast(0),
            )
        }
        // A merge must point at an account from the file; chains are flattened and cycles broken.
        .withMergeTargetsResolved()
    val accountIds = accounts.mapTo(HashSet()) { it.id }

    val challenges = state.challenges
        .keep { it.problems().isEmpty() }
        .distinctBy { it.id }
        .map { it.cleaned() }
    val challengeIds = challenges.mapTo(HashSet()) { it.id }

    val keptTasks = state.tasks
        .keep { isSafeId(it.id) && it.challengeId in challengeIds }
        .distinctBy { it.id }
        .map { it.cleaned() }
    // A link must point to a task of another challenge that isn't linked itself; otherwise it's a normal task.
    val linkable = keptTasks.filter { it.linkedTaskId == null }.associateBy { it.id }
    val tasks = keptTasks.map { task ->
        val link = task.linkedTaskId ?: return@map task
        if (linkable[link]?.challengeId.let { it != null && it != task.challengeId }) task else task.copy(linkedTaskId = null)
    }
    val tasksById = tasks.associateBy { it.id }
    val taskIds = tasks.mapTo(HashSet()) { it.id }

    val participations = state.participations
        .keep { isSafeId(it.id) && it.challengeId in challengeIds && it.userId in accountIds && it.startDate <= it.endDate }
        .distinctBy { it.id }
        // Only switches of the challenge's own tasks; there can't be more than it has tasks.
        .map { p -> if (p.hiddenTaskIds.isEmpty()) p else p.copy(hiddenTaskIds = p.hiddenTaskIds.filterTo(HashSet()) { it in taskIds }) }
        .map { p -> if (p.countedFrom.isEmpty()) p else p.copy(countedFrom = p.countedFrom.cleaned(p.challengeId, tasksById, challengeIds)) }
    val participationIds = participations.mapTo(HashSet()) { it.id }
    val userOfParticipation = participations.associate { it.id to it.userId }

    val completions = state.completions
        .keep { it.participationId in participationIds && it.taskTemplateId in taskIds }
        .distinctBy { it.id }
        .map { it.copy(amount = it.amount?.coerceIn(0, 10_000_000)) }
    // An entry of a task belongs to that participation's user; one without a task to a known user.
    fun ownerOf(participationId: String?, taskId: String?, userId: String): String? = when {
        participationId == null && taskId == null -> userId.takeIf { it in accountIds }
        participationId in participationIds && taskId in taskIds -> userOfParticipation[participationId]
        else -> null
    }
    val timeEntries = state.timeEntries
        .keep { isSafeId(it.id) && it.durationMillis >= 0 && ownerOf(it.participationId, it.taskTemplateId, it.userId) != null }
        .distinctBy { it.id }
        .map { entry ->
            entry.copy(
                userId = ownerOf(entry.participationId, entry.taskTemplateId, entry.userId) ?: entry.userId,
                description = cleanText(entry.description, MAX_ENTRY_DESCRIPTION_LENGTH),
            )
        }
    val notes = state.notes
        .keep { it.participationId in participationIds }
        .distinctBy { it.id }
        .map { it.copy(text = cleanText(it.text, MAX_NOTE_LENGTH)) }
    val validPhotos = state.photos
        .keep { isSafeId(it.id) && it.participationId in participationIds && it.filesAreSafe() }
        .distinctBy { it.id }
        .map { if (it.remoteKey == null) it else it.copy(remoteKey = MediaKeys.cleaned(it.remoteKey)) }
    val photos = validPhotos
        .groupBy { it.participationId to it.date }
        .values
        .flatMap { day -> day.filter { !it.deleted }.take(MAX_PHOTOS_PER_DAY) + day.filter { it.deleted } }
        .also { skipped += validPhotos.size - it.size }
    val timelapses = sanitizeTimelapses(state.timelapses, participations, photos).also { skipped += it.skipped }.kept
    val workTimelapses = state.workTimelapses
        .keep { isSafeId(it.id) && it.participationId in participationIds && it.taskId in taskIds }
        .distinctBy { it.id }
        .map { it.cleaned() }
    val streakFreezes = state.streakFreezes
        .keep { isSafeId(it.id) && it.userId in accountIds }
        .distinctBy { it.id }
    val runningTimers = state.runningTimers
        .keep { ownerOf(it.participationId, it.taskTemplateId, it.userId) != null }
        .map { timer ->
            timer.copy(
                userId = ownerOf(timer.participationId, timer.taskTemplateId, timer.userId) ?: timer.userId,
                description = cleanText(timer.description, MAX_ENTRY_DESCRIPTION_LENGTH),
            )
        }
        .distinctBy { it.userId }
    // Only for known (so safe) ids; a negative time is no time. Not counted as skipped: no data is lost.
    val timerUpdatedAt = state.timerUpdatedAt.filter { (userId, at) -> userId in accountIds && at >= 0 }

    // An event's task link may point at a participation that didn't survive; the event itself stays.
    val calendarEvents = state.calendarEvents
        .keep { isSafeId(it.id) && it.ownerId in accountIds && it.end >= it.start }
        .distinctBy { it.id }
        .map { event ->
            event.copy(
                title = cleanText(event.title, MAX_EVENT_TITLE_LENGTH).trim().ifEmpty { "Event" },
                notes = cleanText(event.notes, MAX_EVENT_NOTES_LENGTH),
                link = event.link?.takeIf { it.participationId in participationIds && it.taskTemplateId in taskIds },
                reminderMinutes = event.reminderMinutes?.coerceIn(0, MAX_EVENT_REMINDER_MINUTES),
            )
        }

    return SanitizedState(
        state = state.copy(
            accounts = accounts,
            challenges = challenges,
            tasks = tasks,
            participations = participations,
            completions = completions,
            timeEntries = timeEntries,
            runningTimers = runningTimers,
            timerUpdatedAt = timerUpdatedAt,
            notes = notes,
            photos = photos,
            timelapses = timelapses,
            workTimelapses = workTimelapses,
            streakFreezes = streakFreezes,
            calendarEvents = calendarEvents,
            currentUserId = state.currentUserId?.takeIf { it in accountIds },
        // Records still under a merged profile move to the profile it was merged into.
        ).withMergedAccountsResolved(),
        skipped = skipped,
    )
}

/**
 * Choices of what counts for a task ([Participation.countedFrom]) that still make sense: only for timed
 * tasks of the participation's own challenge that allow it, counting known challenges and tasks of
 * other challenges. Choices left empty are dropped.
 */
private fun Map<String, CountedSources>.cleaned(
    challengeId: String,
    tasksById: Map<String, TaskTemplate>,
    challengeIds: Set<String>,
): Map<String, CountedSources> =
    filterKeys { id -> tasksById[id]?.let { it.challengeId == challengeId && it.ownSources } == true }
        .mapValues { (_, sources) ->
            CountedSources(
                challengeIds = sources.challengeIds.filterTo(HashSet()) { it in challengeIds && it != challengeId },
                taskIds = sources.taskIds.filterTo(HashSet()) { id -> tasksById[id]?.challengeId.let { it != null && it != challengeId } },
            )
        }
        .filterValues { !it.isEmpty }

private class KeptTimelapses(val kept: List<Timelapse>, val skipped: Int)

/**
 * Timelapses survive an import only with a safe id, a known participation and a sane frame count.
 * Frames must be photos of the same participation; the speed is clamped, a diary day outside the
 * window is dropped, and the video name can only be the timelapse's own (deleting a timelapse
 * deletes that file, so a crafted name could otherwise point at a photo).
 */
private fun sanitizeTimelapses(
    timelapses: List<Timelapse>,
    participations: List<Participation>,
    photos: List<ProgressPhoto>,
): KeptTimelapses {
    val participationById = participations.associateBy { it.id }
    val photoOwner = photos.associate { it.id to it.participationId }
    val kept = timelapses
        .filter { isSafeId(it.id) && it.participationId in participationById && it.photoIds.size <= MAX_TIMELAPSE_FRAMES }
        .distinctBy { it.id }
    return KeptTimelapses(
        kept = kept.map { t ->
            val window = participationById.getValue(t.participationId).window
            t.copy(
                photoIds = t.photoIds.filter { photoOwner[it] == t.participationId }.distinct(),
                fps = clampTimelapseFps(t.fps),
                videoFile = t.videoFile?.takeIf { it == TimelapseRepository.videoFileName(t.id) && PhotoFileNames.isSafe(it) },
                videoFormat = t.videoFormat?.let { cleanText(it, 20) },
                remoteKey = MediaKeys.cleaned(t.remoteKey),
                remoteVideoFormat = t.remoteVideoFormat?.let { cleanText(it, 20) },
                attachedDate = t.attachedDate?.takeIf { it in window },
            )
        },
        skipped = timelapses.size - kept.size,
    )
}

/**
 * A work timelapse from a backup: its frames aren't in the file, so it can't go on recording here
 * and counts as finished. Numbers are kept in range, and the video name can only be its own
 * (deleting it deletes that file).
 */
private fun WorkTimelapse.cleaned(): WorkTimelapse = copy(
    frameCount = frameCount.coerceIn(0, WORK_LAPSE_MAX_FRAMES),
    captureIntervalMs = captureIntervalMs.coerceIn(WORK_LAPSE_START_INTERVAL_MS, MAX_WORK_LAPSE_INTERVAL_MS),
    recordedMs = recordedMs.coerceIn(0, MAX_WORK_LAPSE_INTERVAL_MS * WORK_LAPSE_MAX_FRAMES),
    finished = true,
    videoFile = videoFile?.takeIf { it == WorkLapseRepository.videoFileName(id) },
    videoFormat = videoFormat?.let { cleanText(it, 20) },
    remoteKey = MediaKeys.cleaned(remoteKey),
    remoteVideoFormat = remoteVideoFormat?.let { cleanText(it, 20) },
)

/** A frame a day: far more than any real session ever reaches by doubling. */
private const val MAX_WORK_LAPSE_INTERVAL_MS = 86_400_000L

private fun ProfileImage.isSafe(): Boolean = isSafeId(id) && localFile.isSafeFileOrNull()

private fun ProgressPhoto.filesAreSafe(): Boolean =
    localFile.isSafeFileOrNull() && thumbnailFile.isSafeFileOrNull()

private fun String?.isSafeFileOrNull(): Boolean = this == null || PhotoFileNames.isSafe(this)
