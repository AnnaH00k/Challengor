package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.UserProfile
import tech.hookin.challengor.model.WorkTimelapse

/** An account stored on this device. Moves to the server once sync exists. */
@Serializable
data class LocalAccount(
    val id: String,
    val name: String,
    val email: String,
    val createdAt: Long,
    val role: Role,
    val passwordHash: String,
    val salt: String,
    /** Profile picture, `null` = show the initial. */
    val avatar: ProfileImage? = null,
    /** Created for the creator of an imported challenge file; nobody uses it on this device. */
    val imported: Boolean = false,
    /** Last change of the name or picture, so a later sync keeps the newer one. 0 = before schema 10. */
    val updatedAt: Long = 0L,
    /**
     * Set when this profile was merged into another one (the same person on two devices, see
     * `withAccountMerged`): the id of the profile that holds its data now. Such an account is kept,
     * so the merge syncs, but isn't shown or used anywhere; read accounts with `activeAccounts()`.
     */
    val mergedInto: String? = null,
) {
    fun toProfile(includeEmail: Boolean = false) = UserProfile(
        id = id,
        name = name,
        createdAt = createdAt,
        role = role,
        email = email.takeIf { includeEmail },
        // Bundled pictures (sample creators) have no file in the photo folder but still show.
        avatar = avatar?.takeIf { it.localFile != null || SampleData.bundledAvatarPath(it) != null },
    )
}

/** Everything the app stores locally, saved as one JSON document. */
@Serializable
data class LocalState(
    val accounts: List<LocalAccount> = emptyList(),
    val challenges: List<Challenge> = emptyList(),
    val tasks: List<TaskTemplate> = emptyList(),
    val participations: List<Participation> = emptyList(),
    val completions: List<TaskCompletion> = emptyList(),
    val timeEntries: List<TimeEntry> = emptyList(),
    /** Running timers, at most one per user. Change them only with [withRunningTimers]. */
    val runningTimers: List<RunningTimer> = emptyList(),
    /** User id → time of the last start, stop or change of that user's timer, for a later sync. */
    val timerUpdatedAt: Map<String, Long> = emptyMap(),
    /** Diary lines, at most one per participation and day. */
    val notes: List<DayNote> = emptyList(),
    /** Progress photo metadata; the image files live in `PhotoStorage`. */
    val photos: List<ProgressPhoto> = emptyList(),
    /** Timelapses made from progress photos; exported videos live in `PhotoStorage` too. */
    val timelapses: List<Timelapse> = emptyList(),
    /** Recordings of the user at work; frames and videos live in `WorkLapseStorage`. */
    val workTimelapses: List<WorkTimelapse> = emptyList(),
    /** Streak freezes earned by watching an ad, used ones included; see `StreakCalculator`. */
    val streakFreezes: List<StreakFreeze> = emptyList(),
    /**
     * The day freezes started being earned by ads. Missed days before it keep the old rule of one
     * free freeze per week, so nobody loses a streak over the switch. `null` = no weekly freezes at all.
     */
    val adFreezesSince: LocalDate? = null,
    /** Events planned in the Calendar tab, deleted ones included (soft delete, like everything else). */
    val calendarEvents: List<CalendarEvent> = emptyList(),
    val currentUserId: String? = null,
    /**
     * The app offered to merge old Clockify imports' "Project - Task" challenges into their projects
     * (see `ClockifyImporter.mergeSplitProjects`), so it doesn't offer it on start again.
     */
    val clockifyMergeAsked: Boolean = false,
    /** Bumped when stored data needs an upgrade step; see `LocalStore.migrate`. */
    val schemaVersion: Int = 1,
) {
    /** Lookups over this state, built on first use; never stored. See [StateIndex]. */
    internal val index: StateIndex by lazy { StateIndex(this) }

    companion object {
        /**
         * 3: freezes come from ads, see [adFreezesSince].
         * 4: task recurrence, open-ended timing and the personal challenge; the new fields all have defaults.
         * 5: calendar events ([calendarEvents], empty by default).
         * 6: time entries and timers have a user and may belong to no challenge; no personal challenge.
         * 7: tracking-only challenges and the tracker switches of participations; old Clockify imports converted.
         * 8: an entry of a project has no description apart from its task.
         * 9: billing: participations have a billable switch and hourly rates, entries their own billable switch.
         * 10: accounts have an `updatedAt`, timer changes are stamped in [timerUpdatedAt]; both default to 0/empty.
         * 11: accounts can be merged into another one ([LocalAccount.mergedInto], `null` by default).
         */
        const val SCHEMA_VERSION = 11
    }
}

/**
 * This state with [timers] as its running timers. Every user whose timer was started, stopped,
 * discarded or changed gets [now] in [LocalState.timerUpdatedAt], so a later sync knows which side
 * changed last. Use it for every change of the running timers.
 */
internal fun LocalState.withRunningTimers(timers: List<RunningTimer>, now: Long): LocalState {
    if (timers == runningTimers) return this
    val before = runningTimers.groupBy { it.userId }
    val after = timers.groupBy { it.userId }
    val changed = (before.keys + after.keys).filter { it.isNotEmpty() && before[it] != after[it] }
    return copy(runningTimers = timers, timerUpdatedAt = timerUpdatedAt + changed.associateWith { now })
}
