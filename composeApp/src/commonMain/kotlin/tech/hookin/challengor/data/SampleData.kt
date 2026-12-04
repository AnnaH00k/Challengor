package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.windowFor
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility

/**
 * Challenges that ship with the app, so there is something to browse without a server.
 * Ids are fixed, so seeding can run on every start and after "delete all my data":
 * it adds whatever is missing and brings samples nobody joined up to date.
 * Samples a real user joined keep their tasks (their progress refers to them); only the creator follows.
 * Old samples that are no longer in the list are removed, unless a real user joined them.
 * The challenges themselves live in one file per creator (SamplesHookInTech.kt etc.).
 */
object SampleData {
    /** Same for all samples, so the user's own challenges sort before them under "newest". */
    private const val CREATED_AT = 1_790_000_000_000L // Sept 2026

    private const val SAMPLE_PREFIX = "sample-"
    private const val SAMPLE_USER_PREFIX = "sample-user-"

    /** Whether the challenge is one of the pre-made ones that come with the app. */
    fun isSample(challengeId: String): Boolean = challengeId.startsWith(SAMPLE_PREFIX)

    const val HOOKINTECH = "sample-user-hookintech"
    const val HOOKBOOK = "sample-user-hookbook"
    const val CHALLENGOR = "sample-user-challengor"

    /** Prefix of [ProfileImage.id] for pictures that ship with the app instead of living in the photo folder. */
    const val BUNDLED_AVATAR_PREFIX = "bundled:"

    data class Sample(val id: String, val creatorId: String, val draft: ChallengeDraft)

    val creators: List<LocalAccount> = listOf(
        creator(HOOKINTECH, "HookInTech", "files/avatars/hookintech.jpg"),
        creator(HOOKBOOK, "HookBook", "files/avatars/hookbook.jpg"),
        creator(CHALLENGOR, "ChallengorTeam", "files/avatars/challengor.png"),
    )

    /** The resource path of a bundled picture, or `null` if [picture] is a normal photo. */
    fun bundledAvatarPath(picture: ProfileImage): String? =
        picture.id.takeIf { it.startsWith(BUNDLED_AVATAR_PREFIX) }?.removePrefix(BUNDLED_AVATAR_PREFIX)

    /** All samples. Advent challenges run Dec 1–24 of the next advent seen from [today]. */
    fun challenges(today: LocalDate): List<Sample> {
        val advent = adventTiming(today)
        return hookInTechSamples(advent) + hookBookSamples(advent) + challengorSamples(advent)
    }

    /** Dec 1–24 of this year, or of next year once this year's advent is over. */
    fun adventTiming(today: LocalDate): Timing.Fixed {
        val year = if (today > LocalDate(today.year, 12, 24)) today.year + 1 else today.year
        return Timing.Fixed(LocalDate(year, 12, 1), LocalDate(year, 12, 24))
    }

    /**
     * Removes outdated samples, refreshes changed ones, then adds every sample account, challenge and task
     * that isn't in [state] yet. Returns [state] itself when nothing changed.
     */
    fun seed(state: LocalState, today: LocalDate, now: Long): LocalState {
        val samples = challenges(today)
        val joinedByRealUser = state.participations
            .filter { !it.userId.startsWith(SAMPLE_USER_PREFIX) }
            .mapTo(HashSet()) { it.challengeId }
        val cleaned = removeOldSamples(state, samples.mapTo(HashSet()) { it.id }, joinedByRealUser)
            .let { refreshSamples(it, samples, joinedByRealUser) }
            .let(::refreshCreators)

        val accountIds = cleaned.accounts.mapTo(HashSet()) { it.id }
        val challengeIds = cleaned.challenges.mapTo(HashSet()) { it.id }
        val missing = samples.filter { it.id !in challengeIds }
        val newAccounts = creators.filter { it.id !in accountIds }
        if (missing.isEmpty() && newAccounts.isEmpty()) return if (cleaned == state) state else cleaned

        val newChallenges = missing.map { it.toChallenge() }
        val newTasks = missing.flatMap { it.toTasks() }
        // The creator takes part in their own challenge, as with challenges created in the app.
        val newParticipations = newChallenges.mapNotNull { challenge ->
            val window = challenge.timing.windowFor(today) ?: return@mapNotNull null
            Participation(
                id = "${challenge.id}-creator",
                challengeId = challenge.id,
                userId = challenge.creatorId,
                startDate = window.start,
                endDate = window.end,
                joinedAt = now,
                updatedAt = now,
            )
        }
        return cleaned.copy(
            accounts = cleaned.accounts + newAccounts,
            challenges = cleaned.challenges + newChallenges,
            tasks = cleaned.tasks + newTasks,
            participations = cleaned.participations + newParticipations,
        )
    }

    /**
     * Brings shipped samples up to date. One nobody joined is removed when it differs from its definition,
     * so [seed] adds it again as it is now. One a real user joined only gets its current creator and, task
     * by task (same id), whether participants may count their own time ([TaskTemplate.ownSources]).
     */
    private fun refreshSamples(state: LocalState, samples: List<Sample>, joinedByRealUser: Set<String>): LocalState {
        val existing = state.challenges.associateBy { it.id }
        val tasksByChallenge = state.tasks.filter { isSample(it.challengeId) }.groupBy { it.challengeId }
        val outdated = HashSet<String>()
        val newCreator = HashMap<String, String>()
        // Task id -> the ownSources flag it should have, for joined samples whose flag changed.
        val newOwnSources = HashMap<String, Boolean>()
        for (sample in samples) {
            val current = existing[sample.id] ?: continue
            if (sample.id in joinedByRealUser) {
                if (current.creatorId != sample.creatorId) newCreator[sample.id] = sample.creatorId
                val stored = tasksByChallenge[sample.id].orEmpty().associateBy { it.id }
                sample.toTasks().forEach { task ->
                    stored[task.id]?.takeIf { it.ownSources != task.ownSources }?.let { newOwnSources[it.id] = task.ownSources }
                }
            } else if (current != sample.toChallenge() ||
                tasksByChallenge[sample.id].orEmpty().toSet() != sample.toTasks().toSet()
            ) {
                outdated += sample.id
            }
        }
        if (outdated.isEmpty() && newCreator.isEmpty() && newOwnSources.isEmpty()) return state

        val oldCreator = newCreator.keys.associateWith { existing.getValue(it).creatorId }
        return state.copy(
            challenges = state.challenges.mapNotNull { challenge ->
                when (challenge.id) {
                    in outdated -> null
                    in newCreator -> challenge.copy(creatorId = newCreator.getValue(challenge.id))
                    else -> challenge
                }
            },
            tasks = state.tasks
                .filter { it.challengeId !in outdated }
                .map { task -> newOwnSources[task.id]?.let { task.copy(ownSources = it) } ?: task },
            participations = state.participations.mapNotNull { participation ->
                val id = participation.challengeId
                when {
                    id in outdated -> null
                    // The creator's own run moves to the new creator.
                    id in newCreator && participation.userId == oldCreator[id] ->
                        participation.copy(userId = newCreator.getValue(id))
                    else -> participation
                }
            },
        )
    }

    /** Gives the sample accounts their current name and picture. */
    private fun refreshCreators(state: LocalState): LocalState {
        val byId = creators.associateBy { it.id }
        if (state.accounts.none { account -> byId[account.id]?.let { it.name != account.name || it.avatar != account.avatar } == true }) {
            return state
        }
        return state.copy(
            accounts = state.accounts.map { account ->
                byId[account.id]?.let { account.copy(name = it.name, avatar = it.avatar) } ?: account
            },
        )
    }

    /**
     * Drops sample challenges that are no longer shipped and that no real user joined,
     * with their tasks and participations, plus sample accounts nobody needs anymore.
     * Returns [state] itself when there is nothing to remove.
     */
    private fun removeOldSamples(state: LocalState, currentIds: Set<String>, joinedByRealUser: Set<String>): LocalState {
        val oldIds = state.challenges
            .filter { it.id.startsWith(SAMPLE_PREFIX) && it.id !in currentIds && it.id !in joinedByRealUser }
            .mapTo(HashSet()) { it.id }

        val challenges = state.challenges.filter { it.id !in oldIds }
        val owners = challenges.mapTo(HashSet()) { it.creatorId }
        val creatorIds = creators.mapTo(HashSet()) { it.id }
        val accounts = state.accounts.filter {
            !it.id.startsWith(SAMPLE_USER_PREFIX) || it.id in creatorIds || it.id in owners
        }
        if (oldIds.isEmpty() && accounts.size == state.accounts.size) return state

        return state.copy(
            accounts = accounts,
            challenges = challenges,
            tasks = state.tasks.filter { it.challengeId !in oldIds },
            participations = state.participations.filter { it.challengeId !in oldIds },
        )
    }

    internal fun Sample.toChallenge() = Challenge(
        id = id,
        creatorId = creatorId,
        title = draft.title,
        description = draft.description,
        topics = draft.topics,
        visibility = draft.visibility,
        scheduleMode = draft.scheduleMode,
        timing = draft.timing,
        createdAt = CREATED_AT,
        updatedAt = CREATED_AT,
    )

    internal fun Sample.toTasks(): List<TaskTemplate> = draft.cleanTasks.flatMap { (dayIndex, drafts) ->
        drafts.mapIndexed { position, task ->
            TaskTemplate(
                id = "$id-task-${dayIndex ?: "d"}-$position",
                challengeId = id,
                dayIndex = dayIndex,
                title = task.title,
                position = position,
                updatedAt = CREATED_AT,
                target = task.targetValue,
                unit = task.unitValue,
                timed = task.isTimed,
                ownSources = task.allowsOwnSources,
            )
        }
    }

    private fun creator(id: String, name: String, avatarPath: String) = LocalAccount(
        id = id,
        name = name,
        email = "",
        createdAt = CREATED_AT,
        role = Role.USER,
        // No password: nobody can log in as a sample creator.
        passwordHash = "",
        salt = "",
        avatar = ProfileImage(id = BUNDLED_AVATAR_PREFIX + avatarPath, localFile = null, updatedAt = CREATED_AT),
    )
}

// Builders for the sample files.

/** The same [tasks] every day for [days] days. */
internal fun daily(title: String, description: String, topics: String, days: Int, vararg tasks: TaskDraft) =
    ChallengeDraft(
        title = title,
        description = description,
        topicsInput = topics,
        scheduleMode = ScheduleMode.DAILY_REPEAT,
        timing = Timing.Relative(days),
        visibility = Visibility.PUBLIC,
        tasks = mapOf(null to tasks.toList()),
    )

/** The same [tasks] every day within a fixed calendar window, e.g. advent. */
internal fun daily(title: String, description: String, topics: String, timing: Timing, vararg tasks: TaskDraft) =
    daily(title, description, topics, 1, *tasks).copy(timing = timing)

/** Different tasks per day; day 0 is the first day. Runs [days] days from joining. */
internal fun plan(title: String, description: String, topics: String, days: Int, tasks: Map<Int, List<TaskDraft>>) =
    plan(title, description, topics, Timing.Relative(days), tasks)

/** Different tasks per day within a fixed calendar window, e.g. advent. */
internal fun plan(title: String, description: String, topics: String, timing: Timing, tasks: Map<Int, List<TaskDraft>>) =
    ChallengeDraft(
        title = title,
        description = description,
        topicsInput = topics,
        scheduleMode = ScheduleMode.DAY_PLAN,
        timing = timing,
        visibility = Visibility.PUBLIC,
        tasks = buildMap<Int?, List<TaskDraft>> { putAll(tasks) },
    )

/** One plain task per day, in order. */
internal fun oneTaskPerDay(titles: List<String>): Map<Int, List<TaskDraft>> =
    titles.withIndex().associate { (day, title) -> day to listOf(task(title)) }

internal fun task(title: String) = TaskDraft(title = title)

internal fun measured(title: String, target: Int, unit: String) =
    TaskDraft(title = title, measured = true, target = target.toString(), unit = unit)

/** A timed task; [ownSources] lets each participant choose their own challenges whose time fills it. */
internal fun timed(title: String, minutes: Int, ownSources: Boolean = false) =
    TaskDraft(title = title, measured = true, target = minutes.toString(), timed = true, ownSources = ownSources)
