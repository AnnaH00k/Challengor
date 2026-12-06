@file:OptIn(kotlin.time.ExperimentalTime::class)

package tech.hookin.challengor.data

import tech.hookin.challengor.model.RunningTimer

// Merging two profiles of the same person (one per device) into one. See LocalAccount.mergedInto.

/**
 * This state with the profile [fromId] merged into [intoId] (or into the profile [intoId] was merged
 * into): its participations, time entries, running timer, streak freezes, own challenges and calendar
 * events move to the target. Completions, notes, photos and timelapses belong to participations, so
 * they follow. The target gets the old profile's picture if it has none. Every moved record gets [now]
 * as its change time, so the move wins against older copies on other devices.
 *
 * The old account stays with [LocalAccount.mergedInto] set (and [now] as its change time), so the
 * merge syncs; the current user moves along. Pure: the same inputs give the same result, so another
 * device doing the same merge gets the same records. Merging again changes nothing. Returns this state
 * (resolved, see [withMergedAccountsResolved]) if either profile is unknown, a sample or already merged.
 */
internal fun LocalState.withAccountMerged(fromId: String, intoId: String, now: Long): LocalState {
    val base = withMergedAccountsResolved()
    val into = mergeTargets(base.accounts)[intoId] ?: intoId
    val from = base.accounts.find { it.id == fromId }
    val target = base.accounts.find { it.id == into }
    if (from == null || target == null || from.id == target.id || from.mergedInto != null) return base
    if (isSampleAccount(from.id) || isSampleAccount(target.id)) return base
    val takesPicture = target.avatar == null && from.avatar != null
    val accounts = base.accounts.map { account ->
        when (account.id) {
            from.id -> account.copy(mergedInto = target.id, updatedAt = now)
            target.id -> if (takesPicture) account.copy(avatar = from.avatar, updatedAt = now) else account
            else -> account
        }
    }
    // Accounts merged into the old profile before now point at the target too (flattened, no new time).
    return base.copy(accounts = accounts).withRecordsMoved(mapOf(from.id to target.id), stamp = now).withMergedAccountsResolved()
}

/**
 * This state with every merged account resolved (see [mergeTargets]) and everything still written
 * under a merged account moved to its final profile: participations, time entries, the running timer,
 * streak freezes, own challenges, calendar events and the current user. Runs after every sync merge and
 * import, for records that an offline device wrote under the old id after the merge.
 *
 * Change times stay as they are: every device moves the same records the same way, so equal times still
 * mean equal records and all devices end up the same. An edit made later on the offline device still
 * wins, which a fresh change time here would prevent. Returns this state itself if nothing is merged.
 */
internal fun LocalState.withMergedAccountsResolved(): LocalState {
    val resolved = accounts.withMergeTargetsResolved()
    val targets = resolved.mapNotNull { account -> account.mergedInto?.let { account.id to it } }.toMap()
    if (targets.isEmpty()) return if (resolved === accounts) this else copy(accounts = resolved)
    val moved = copy(accounts = resolved).withRecordsMoved(targets, stamp = null)
    return if (moved == this) this else moved
}

/**
 * These accounts with every [LocalAccount.mergedInto] pointing straight at its final profile (see
 * [mergeTargets]); links to unknown accounts and broken cycles are cleared. Change times stay. Returns
 * this list itself if nothing changes.
 */
internal fun List<LocalAccount>.withMergeTargetsResolved(): List<LocalAccount> {
    if (none { it.mergedInto != null }) return this
    val targets = mergeTargets(this)
    var changed = false
    val resolved = map { account ->
        val target = targets[account.id]
        if (account.mergedInto == target) account else account.copy(mergedInto = target).also { changed = true }
    }
    return if (changed) resolved else this
}

/**
 * The final profile of every merged account ([LocalAccount.mergedInto]): chains are followed to their end,
 * links to unknown accounts or to the account itself are ignored, and cycles are broken. A cycle only comes
 * from two devices merging the other way round at about the same time; the member whose merge is the oldest
 * (lowest `updatedAt`, then the smallest id) stays a profile, so the newest choice holds. Pure, so every
 * device gets the same answer.
 */
internal fun mergeTargets(accounts: List<LocalAccount>): Map<String, String> {
    val byId = accounts.associateBy { it.id }
    val links = HashMap<String, String>()
    for (account in accounts) {
        val into = account.mergedInto ?: continue
        if (into != account.id && into in byId) links[account.id] = into
    }
    if (links.isEmpty()) return emptyMap()
    while (true) {
        val cycle = findCycle(links) ?: break
        links.remove(cycle.minWith(compareBy({ byId.getValue(it).updatedAt }, { it })))
    }
    return links.keys.associateWith { start ->
        var at = start
        while (true) at = links[at] ?: break
        at
    }
}

/** One cycle of [links] (each id points at most at one other), or `null`. Cycles never share members. */
private fun findCycle(links: Map<String, String>): List<String>? {
    val done = HashSet<String>()
    for (start in links.keys.sorted()) {
        if (start in done) continue
        val path = LinkedHashSet<String>()
        var at: String? = start
        while (at != null && at !in done && path.add(at)) at = links[at]
        if (at != null && at in path) return path.toList().dropWhile { it != at }
        done += path
    }
    return null
}

/**
 * Moves every record of a user in [targets] (old id → new id) to the new id. With a [stamp], moved
 * records get it as their change time and each target's timer is stamped with it too.
 */
private fun LocalState.withRecordsMoved(targets: Map<String, String>, stamp: Long?): LocalState {
    val (timers, timerStamps) = movedTimers(targets, stamp)
    return copy(
        participations = participations.mapChanged { p ->
            targets[p.userId]?.let { p.copy(userId = it, updatedAt = stamp ?: p.updatedAt) } ?: p
        },
        timeEntries = timeEntries.mapChanged { e ->
            targets[e.userId]?.let { e.copy(userId = it, updatedAt = stamp ?: e.updatedAt) } ?: e
        },
        // Freezes have no change time; they are merged by id, and every device moves them the same way.
        streakFreezes = streakFreezes.mapChanged { f -> targets[f.userId]?.let { f.copy(userId = it) } ?: f },
        challenges = challenges.mapChanged { c ->
            targets[c.creatorId]?.let { c.copy(creatorId = it, updatedAt = stamp ?: c.updatedAt) } ?: c
        },
        calendarEvents = calendarEvents.mapChanged { e ->
            targets[e.ownerId]?.let { e.copy(ownerId = it, updatedAt = stamp ?: e.updatedAt) } ?: e
        },
        runningTimers = timers,
        timerUpdatedAt = timerStamps,
        currentUserId = currentUserId?.let { targets[it] ?: it },
    )
}

/**
 * The running timers with each old user's timer slot folded into its target's: the side whose
 * `timerUpdatedAt` is newer wins (its timer, or none), and a tie keeps the target's timer if it has one.
 * The old user's timer and change time are dropped. With a [stamp], each target's change time becomes it.
 */
private fun LocalState.movedTimers(targets: Map<String, String>, stamp: Long?): Pair<List<RunningTimer>, Map<String, Long>> {
    val froms = (runningTimers.map { it.userId } + timerUpdatedAt.keys).filter { it in targets }.distinct().sorted()
    if (froms.isEmpty()) return runningTimers to timerUpdatedAt
    val slots = HashMap<String, RunningTimer>()
    runningTimers.forEach { slots[it.userId] = it }
    val stamps = HashMap<String, Long>(timerUpdatedAt)
    val intos = HashSet<String>()
    for (from in froms) {
        val into = targets.getValue(from)
        intos += into
        val fromStamp = stamps.remove(from) ?: 0L
        val fromTimer = slots.remove(from)
        val intoStamp = stamps[into] ?: 0L
        if (fromStamp > intoStamp || (fromStamp == intoStamp && into !in slots)) {
            if (fromTimer != null) slots[into] = fromTimer.copy(userId = into) else slots.remove(into)
            if (fromStamp > 0) stamps[into] = fromStamp
        }
        if (stamp != null) stamps[into] = stamp
    }
    val timers = runningTimers.filter { it.userId !in targets && it.userId !in intos } + intos.sorted().mapNotNull { slots[it] }
    return timers to stamps
}

private fun isSampleAccount(id: String) = id.startsWith("sample-")

/** Like [map], but returns this list itself when [transform] returned every element unchanged. */
private inline fun <T> List<T>.mapChanged(transform: (T) -> T): List<T> {
    var changed = false
    val mapped = map { old -> transform(old).also { if (it !== old) changed = true } }
    return if (changed) mapped else this
}
