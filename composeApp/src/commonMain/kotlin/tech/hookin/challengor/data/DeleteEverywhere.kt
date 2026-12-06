@file:OptIn(kotlin.time.ExperimentalTime::class)

package tech.hookin.challengor.data

/**
 * "Delete everywhere" while sync is on: every synced record is soft-deleted with [now] as its change time,
 * so the deletion wins on every other device at their next sync. Challenges, tasks, time entries, events,
 * notes, photos and timelapses get `deleted`, participations `left`, completions `done = false`, and every
 * user's running timer stops. Photo and video file names are cleared (the files are deleted separately).
 *
 * Kept: the sample challenges, their tasks and the sample creators' own participations (every device has
 * its own), the profiles (accounts have no soft delete; their data is gone) and the streak freezes (they
 * can't be deleted through sync). Pure.
 */
internal fun LocalState.withAllDataDeletedEverywhere(now: Long): LocalState {
    val keptParticipations = participations.filter { isSampleId(it.userId) }.mapTo(HashSet()) { it.id }
    val users = (timerUpdatedAt.keys + runningTimers.map { it.userId } + accounts.map { it.id })
        .filter { it.isNotEmpty() && !isSampleId(it) }
    return copy(
        challenges = challenges.map { if (SampleData.isSample(it.id)) it else it.copy(deleted = true, updatedAt = now) },
        tasks = tasks.map {
            if (SampleData.isSample(it.challengeId) || isSampleId(it.id)) it else it.copy(deleted = true, updatedAt = now)
        },
        participations = participations.map { if (it.id in keptParticipations) it else it.copy(left = true, updatedAt = now) },
        completions = completions.map {
            if (it.participationId in keptParticipations) it else it.copy(done = false, amount = null, updatedAt = now)
        },
        timeEntries = timeEntries.map { it.copy(deleted = true, updatedAt = now) },
        // Stamped for every user, so a timer still running on another device stops there too.
        runningTimers = runningTimers.filter { isSampleId(it.userId) },
        timerUpdatedAt = timerUpdatedAt + users.associateWith { now },
        notes = notes.map { if (it.participationId in keptParticipations) it else it.copy(text = "", deleted = true, updatedAt = now) },
        photos = photos.map {
            if (it.participationId in keptParticipations) it
            else it.copy(deleted = true, localFile = null, thumbnailFile = null, updatedAt = now)
        },
        timelapses = timelapses.map {
            if (it.participationId in keptParticipations) it
            else it.copy(deleted = true, videoFile = null, videoFormat = null, updatedAt = now)
        },
        workTimelapses = workTimelapses.map {
            if (it.participationId in keptParticipations) it
            else it.copy(deleted = true, videoFile = null, videoFormat = null, updatedAt = now)
        },
        calendarEvents = calendarEvents.map { it.copy(deleted = true, updatedAt = now) },
    )
}

private fun isSampleId(id: String) = id.startsWith("sample-")
