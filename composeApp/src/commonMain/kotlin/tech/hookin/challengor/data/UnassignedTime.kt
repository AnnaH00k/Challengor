package tech.hookin.challengor.data

import tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH

// Upgrade steps for time tracking without a challenge (schema 6), used by LocalStore.migrate and the
// backup import.

/**
 * Fills in the user of time entries and running timers stored before they had one, from their
 * participation's owner. Entries whose participation is gone keep an empty user and so belong to nobody.
 */
internal fun LocalState.withTimeOwners(): LocalState {
    val ownerOf = participations.associate { it.id to it.userId }
    return copy(
        timeEntries = timeEntries.map { entry ->
            if (entry.userId.isNotEmpty()) entry else entry.copy(userId = entry.participationId?.let(ownerOf::get).orEmpty())
        },
        runningTimers = runningTimers.map { timer ->
            if (timer.userId.isNotEmpty()) timer else timer.copy(userId = timer.participationId?.let(ownerOf::get).orEmpty())
        },
    )
}

/**
 * Removes the hidden "Everyday" challenges of the personal tasks, which the app no longer has.
 * Their time stays, as unassigned entries of the same user with the task's title as description;
 * a timer running for one of their tasks keeps running, unassigned. The challenge, its tasks and
 * participations are soft-deleted and its completions unticked, so they no longer count anywhere
 * (the streak included). Does nothing if there is no personal challenge.
 */
internal fun LocalState.withoutPersonalChallenges(now: Long): LocalState {
    val personalIds = challenges.filter { it.personal && !it.deleted }.mapTo(HashSet()) { it.id }
    if (personalIds.isEmpty()) return this
    val participationIds = participations.filter { it.challengeId in personalIds }.mapTo(HashSet()) { it.id }
    val titleOf = tasks.filter { it.challengeId in personalIds }.associate { it.id to it.title }
    fun describe(taskId: String?) = taskId?.let(titleOf::get).orEmpty().take(MAX_ENTRY_DESCRIPTION_LENGTH)

    return copy(
        timeEntries = timeEntries.map { entry ->
            if (entry.participationId !in participationIds) return@map entry
            entry.copy(
                participationId = null,
                taskTemplateId = null,
                description = entry.description.ifBlank { describe(entry.taskTemplateId) },
                updatedAt = now,
            )
        },
        runningTimers = runningTimers.map { timer ->
            if (timer.participationId !in participationIds) return@map timer
            timer.copy(
                participationId = null,
                taskTemplateId = null,
                description = timer.description.ifBlank { describe(timer.taskTemplateId) },
            )
        },
        challenges = challenges.map { if (it.id in personalIds) it.copy(deleted = true, updatedAt = now) else it },
        tasks = tasks.map { if (it.challengeId in personalIds && !it.deleted) it.copy(deleted = true, updatedAt = now) else it },
        participations = participations.map {
            if (it.id in participationIds && !it.left) it.copy(left = true, updatedAt = now) else it
        },
        completions = completions.map {
            if (it.participationId in participationIds && (it.done || it.amount != null)) {
                it.copy(done = false, amount = null, updatedAt = now)
            } else {
                it
            }
        },
    )
}
