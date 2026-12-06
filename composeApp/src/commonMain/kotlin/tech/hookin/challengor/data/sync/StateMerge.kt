package tech.hookin.challengor.data.sync

import tech.hookin.challengor.data.LocalAccount
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.SampleData
import tech.hookin.challengor.data.TimedDay
import tech.hookin.challengor.data.withMergedAccountsResolved
import tech.hookin.challengor.data.withTimedAmounts
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.TimeEntry

/**
 * This device's state with the states of other devices merged in. Pure; the same inputs always give
 * the same result, whatever the order of [remotes], and merging the result again changes nothing.
 *
 * - Records with an id and `updatedAt`: union by id, the higher `updatedAt` wins, a tie keeps the local one.
 *   Deletions travel as soft deletes (`deleted`, `left`, `done = false`).
 * - Device-local fields (photo and video file names, the profile picture file) always come from the
 *   local record, or are empty if the record is new here.
 * - Sample challenges, their tasks and the sample accounts are always the local ones.
 * - Streak freezes: union by id. Running timers: per user, the side with the newer `timerUpdatedAt`.
 * - `adFreezesSince` is the earliest, `clockifyMergeAsked` is set if set anywhere, `currentUserId` is local.
 * - Profiles merged into another one ([LocalAccount.mergedInto]) are resolved, and records still written
 *   under such a profile (by a device that was offline during the merge) move to its target.
 * - Afterwards the timed and linked day results of changed time entries are worked out again.
 *
 * Returns [local] itself when nothing changed, so the store isn't rewritten.
 */
fun mergeStates(local: LocalState, remotes: List<LocalState>): LocalState {
    if (remotes.isEmpty()) return local
    val (timers, timerStamps) = mergeTimers(local, remotes)
    val merged = local.copy(
        accounts = mergeRecords(local.accounts, remotes.map { it.accounts }, { it.id }, { it.updatedAt }) { isSampleId(it.id) },
        challenges = mergeRecords(local.challenges, remotes.map { it.challenges }, { it.id }, { it.updatedAt }) {
            SampleData.isSample(it.id)
        },
        tasks = mergeRecords(local.tasks, remotes.map { it.tasks }, { it.id }, { it.updatedAt }) {
            SampleData.isSample(it.challengeId) || isSampleId(it.id)
        },
        participations = mergeRecords(local.participations, remotes.map { it.participations }, { it.id }, { it.updatedAt }),
        completions = mergeRecords(local.completions, remotes.map { it.completions }, { it.id }, { it.updatedAt }),
        timeEntries = mergeRecords(local.timeEntries, remotes.map { it.timeEntries }, { it.id }, { it.updatedAt }),
        runningTimers = timers,
        timerUpdatedAt = timerStamps,
        notes = mergeRecords(local.notes, remotes.map { it.notes }, { it.id }, { it.updatedAt }),
        photos = mergeRecords(local.photos, remotes.map { it.photos }, { it.id }, { it.updatedAt }),
        timelapses = mergeRecords(local.timelapses, remotes.map { it.timelapses }, { it.id }, { it.updatedAt }),
        workTimelapses = mergeRecords(local.workTimelapses, remotes.map { it.workTimelapses }, { it.id }, { it.updatedAt }),
        streakFreezes = mergeRecords(local.streakFreezes, remotes.map { it.streakFreezes }, { it.id }, { 0L }),
        adFreezesSince = (remotes.map { it.adFreezesSince } + local.adFreezesSince).filterNotNull().minOrNull(),
        calendarEvents = mergeRecords(local.calendarEvents, remotes.map { it.calendarEvents }, { it.id }, { it.updatedAt }),
        clockifyMergeAsked = local.clockifyMergeAsked || remotes.any { it.clockifyMergeAsked },
    ).withDeviceLocalFieldsFrom(local).withMergedAccountsResolved().withRecountedTime(local)
    return if (merged == local) local else merged
}

/**
 * For "Use the folder's data": the other devices' merged states replace this device's data. Only the
 * sample records and the device-local file names of records that are still there are kept from [local].
 * [remotes] should be newest first: if [local]'s user isn't in them, the first remote's user is taken.
 */
fun stateFromRemotes(local: LocalState, remotes: List<LocalState>): LocalState {
    val base = LocalState(
        accounts = local.accounts.filter { isSampleId(it.id) },
        challenges = local.challenges.filter { SampleData.isSample(it.id) },
        tasks = local.tasks.filter { SampleData.isSample(it.challengeId) || isSampleId(it.id) },
        currentUserId = local.currentUserId,
        schemaVersion = local.schemaVersion,
    )
    val merged = mergeStates(base, remotes).withDeviceLocalFieldsFrom(local)
    val users = merged.accounts.mapTo(HashSet()) { it.id }
    val currentUserId = local.currentUserId?.takeIf { it in users }
        ?: remotes.firstNotNullOfOrNull { remote -> remote.currentUserId?.takeIf { it in users } }
    // A current user that was merged into another profile becomes that profile.
    return merged.copy(currentUserId = currentUserId).withMergedAccountsResolved()
}

private fun isSampleId(id: String) = id.startsWith("sample-")

/**
 * [local] with the newer remote records. For an id found in several remotes, the one with the highest
 * [stamp] counts; if they tie but differ, the smaller text form, so the order of [remotes] never matters.
 * New records are added after the local ones, sorted by id. Records [localOnly] accepts are never taken
 * from a remote. Returns [local] itself if nothing is newer.
 */
private fun <T : Any> mergeRecords(
    local: List<T>,
    remotes: List<List<T>>,
    id: (T) -> String,
    stamp: (T) -> Long,
    localOnly: (T) -> Boolean = { false },
): List<T> {
    val best = HashMap<String, T>()
    for (list in remotes) {
        for (record in list) {
            if (localOnly(record)) continue
            val key = id(record)
            val current = best[key]
            if (current == null || isBetter(record, current, stamp)) best[key] = record
        }
    }
    if (best.isEmpty()) return local
    var changed = false
    val localIds = HashSet<String>(local.size * 2)
    val kept = local.map { record ->
        val key = id(record)
        localIds += key
        val remote = best[key]
        if (remote != null && !localOnly(record) && stamp(remote) > stamp(record)) {
            changed = true
            remote
        } else {
            record
        }
    }
    val added = best.values.filter { id(it) !in localIds }.sortedBy(id)
    if (!changed && added.isEmpty()) return local
    return kept + added
}

private fun <T : Any> isBetter(candidate: T, current: T, stamp: (T) -> Long): Boolean {
    val a = stamp(candidate)
    val b = stamp(current)
    return a > b || (a == b && candidate != current && candidate.toString() < current.toString())
}

/**
 * Per user, the running timer of the side whose `timerUpdatedAt` is newest (its timer, or none); a tie
 * keeps the local one. Each user keeps the newest change time.
 */
private fun mergeTimers(local: LocalState, remotes: List<LocalState>): Pair<List<RunningTimer>, Map<String, Long>> {
    val users = (remotes.flatMap { it.timerUpdatedAt.keys + it.runningTimers.map(RunningTimer::userId) } +
        local.timerUpdatedAt.keys + local.runningTimers.map(RunningTimer::userId))
        .filter { it.isNotEmpty() }.distinct().sorted()
    val winners = HashMap<String, LocalState>()
    for (user in users) {
        val localStamp = local.timerUpdatedAt[user] ?: 0L
        val newer = remotes.filter { (it.timerUpdatedAt[user] ?: 0L) > localStamp }
        if (newer.isEmpty()) continue
        winners[user] = newer.reduce { best, next ->
            val a = next.timerUpdatedAt[user] ?: 0L
            val b = best.timerUpdatedAt[user] ?: 0L
            val nextTimers = next.runningTimers.filter { it.userId == user }.toString()
            val bestTimers = best.runningTimers.filter { it.userId == user }.toString()
            if (a > b || (a == b && nextTimers < bestTimers)) next else best
        }
    }
    if (winners.isEmpty()) return local.runningTimers to local.timerUpdatedAt
    val timers = local.runningTimers.filter { it.userId !in winners } +
        winners.keys.sorted().flatMap { user -> winners.getValue(user).runningTimers.filter { it.userId == user }.take(1) }
    val stamps = local.timerUpdatedAt + winners.mapValues { (user, state) -> state.timerUpdatedAt.getValue(user) }
    return timers to stamps
}

/**
 * This state with the device-local fields of [local]: file names of photos, profile pictures and
 * exported videos. A record that isn't in [local] gets none (media sync fills them in later); a
 * profile picture that changed keeps no file either, nor does a timelapse whose frames or speed
 * changed. Bundled pictures ship with the app and stay. `remoteKey`s are synced data and travel
 * with their record.
 */
internal fun LocalState.withDeviceLocalFieldsFrom(local: LocalState): LocalState {
    val localAccounts = local.accounts.associateBy { it.id }
    val localPhotos = local.photos.associateBy { it.id }
    val localTimelapses = local.timelapses.associateBy { it.id }
    val localWorkLapses = local.workTimelapses.associateBy { it.id }
    fun avatarOf(account: LocalAccount): LocalAccount {
        val avatar = account.avatar ?: return account
        if (SampleData.bundledAvatarPath(avatar) != null) return account
        val file = localAccounts[account.id]?.avatar?.takeIf { it.id == avatar.id }?.localFile
        return if (avatar.localFile == file) account else account.copy(avatar = avatar.copy(localFile = file))
    }
    return copy(
        accounts = accounts.mapIfChanged { if (it === localAccounts[it.id]) it else avatarOf(it) },
        photos = photos.mapIfChanged { photo ->
            val own = localPhotos[photo.id]
            when {
                photo === own -> photo
                photo.localFile == own?.localFile && photo.thumbnailFile == own?.thumbnailFile -> photo
                else -> photo.copy(localFile = own?.localFile, thumbnailFile = own?.thumbnailFile)
            }
        },
        timelapses = timelapses.mapIfChanged { lapse ->
            // A video made from other frames or at another speed no longer matches the timelapse.
            val own = localTimelapses[lapse.id]?.takeIf { it.photoIds == lapse.photoIds && it.fps == lapse.fps }
            when {
                lapse === own -> lapse
                lapse.videoFile == own?.videoFile && lapse.videoFormat == own?.videoFormat -> lapse
                else -> lapse.copy(videoFile = own?.videoFile, videoFormat = own?.videoFormat)
            }
        },
        workTimelapses = workTimelapses.mapIfChanged { lapse ->
            val own = localWorkLapses[lapse.id]
            when {
                lapse === own -> lapse
                lapse.videoFile == own?.videoFile && lapse.videoFormat == own?.videoFormat -> lapse
                else -> lapse.copy(videoFile = own?.videoFile, videoFormat = own?.videoFormat)
            }
        },
    )
}

/** Like [map], but returns this list itself when [transform] returned every element unchanged. */
private inline fun <T> List<T>.mapIfChanged(transform: (T) -> T): List<T> {
    var changed = false
    val mapped = map { old -> transform(old).also { if (it !== old) changed = true } }
    return if (changed) mapped else this
}

/**
 * Works out the timed and linked day results again for every task day whose time entries differ
 * from [local], as the device itself does after a change (`withTimedAmount`). The results get one
 * change time after all others in the state, so all devices make the same records.
 */
private fun LocalState.withRecountedTime(local: LocalState): LocalState {
    if (timeEntries === local.timeEntries) return this
    val before = local.timeEntries.associateBy { it.id }
    val days = HashSet<TimedDay>()
    for (entry in timeEntries) {
        val old = before[entry.id]
        if (old == entry) continue
        entry.timedDay()?.let(days::add)
        old?.timedDay()?.let(days::add)
    }
    if (days.isEmpty()) return this
    val stamp = maxOf(timeEntries.maxOfOrNull { it.updatedAt } ?: 0L, completions.maxOfOrNull { it.updatedAt } ?: 0L) + 1
    return withTimedAmounts(days.sortedWith(compareBy({ it.participationId }, { it.taskId }, { it.date })), stamp)
}

private fun TimeEntry.timedDay(): TimedDay? {
    val participation = participationId ?: return null
    val task = taskTemplateId ?: return null
    return TimedDay(participation, task, date)
}
