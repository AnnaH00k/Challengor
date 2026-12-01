package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.windowFor
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility

/**
 * Challenges that ship with the app, so there is something to browse without a server.
 * Ids are fixed: seeding adds whatever is missing and never touches existing rows,
 * so it can run on every start and after "delete all my data".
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
    const val ADVENTURER = "sample-user-adventure"

    data class Sample(val id: String, val creatorId: String, val draft: ChallengeDraft)

    val creators: List<LocalAccount> = listOf(
        creator(HOOKINTECH, "HookInTech"),
        creator(HOOKBOOK, "HookBook"),
        creator(CHALLENGOR, "ChallengorTeam"),
        creator(ADVENTURER, "Adventurer"),
    )

    /** All samples. Advent challenges run Dec 1–24 of the next advent seen from [today]. */
    fun challenges(today: LocalDate): List<Sample> {
        val advent = adventTiming(today)
        return hookInTechSamples(advent) + hookBookSamples() + challengorSamples(advent) + adventurerSamples()
    }

    /** Dec 1–24 of this year, or of next year once this year's advent is over. */
    fun adventTiming(today: LocalDate): Timing.Fixed {
        val year = if (today > LocalDate(today.year, 12, 24)) today.year + 1 else today.year
        return Timing.Fixed(LocalDate(year, 12, 1), LocalDate(year, 12, 24))
    }

    /** Removes outdated samples, then adds every sample account, challenge and task that isn't in [state] yet. */
    fun seed(state: LocalState, today: LocalDate, now: Long): LocalState {
        val samples = challenges(today)
        val cleaned = removeOldSamples(state, samples.mapTo(HashSet()) { it.id })

        val accountIds = cleaned.accounts.mapTo(HashSet()) { it.id }
        val challengeIds = cleaned.challenges.mapTo(HashSet()) { it.id }
        val missing = samples.filter { it.id !in challengeIds }
        val newAccounts = creators.filter { it.id !in accountIds }
        if (missing.isEmpty() && newAccounts.isEmpty()) return cleaned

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
     * Drops sample challenges that are no longer shipped and that no real user joined,
     * with their tasks and participations, plus sample accounts nobody needs anymore.
     * Returns [state] itself when there is nothing to remove.
     */
    private fun removeOldSamples(state: LocalState, currentIds: Set<String>): LocalState {
        val joinedByRealUser = state.participations
            .filter { !it.userId.startsWith(SAMPLE_USER_PREFIX) }
            .mapTo(HashSet()) { it.challengeId }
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

    private fun Sample.toChallenge() = Challenge(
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

    private fun Sample.toTasks(): List<TaskTemplate> = draft.cleanTasks.flatMap { (dayIndex, drafts) ->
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
            )
        }
    }

    private fun creator(id: String, name: String) = LocalAccount(
        id = id,
        name = name,
        email = "",
        createdAt = CREATED_AT,
        role = Role.USER,
        // No password: nobody can log in as a sample creator.
        passwordHash = "",
        salt = "",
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

internal fun timed(title: String, minutes: Int) =
    TaskDraft(title = title, measured = true, target = minutes.toString(), timed = true)
