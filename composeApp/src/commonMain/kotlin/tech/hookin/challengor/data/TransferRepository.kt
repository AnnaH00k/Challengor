package tech.hookin.challengor.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.TaskTemplate

/** One challenge as a file, so it can be sent to others without a server. */
@Serializable
data class ChallengeFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val challenge: Challenge,
    val tasks: List<TaskTemplate>,
    val creatorName: String,
) {
    companion object {
        const val FORMAT = "challengor-challenge"
    }
}

/** Everything stored on this device, so it can be moved to another device. */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long,
    val state: LocalState,
    val theme: AppTheme,
) {
    companion object {
        const val FORMAT = "challengor-backup"
    }
}

sealed interface ChallengeImport {
    data class Imported(val challengeId: String) : ChallengeImport

    /** The challenge is already on this device; nothing changed. */
    data class AlreadyThere(val challengeId: String) : ChallengeImport

    data object Invalid : ChallengeImport
}

/** Exports and imports challenge files and full backups. Stand-in for sync until the server exists. */
class TransferRepository(
    private val store: LocalStore,
    private val preferences: AppPreferences,
    private val clock: AppClock,
) {
    private val fileJson = Json(AppJson) { prettyPrint = true }

    /** The challenge with its current tasks as file content, or `null` if it doesn't exist. */
    fun exportChallenge(challengeId: String): String? {
        val state = store.current
        val challenge = state.challenge(challengeId) ?: return null
        val file = ChallengeFile(
            challenge = challenge,
            tasks = state.tasksOf(challengeId),
            creatorName = state.account(challenge.creatorId)?.name ?: "Unknown",
        )
        return fileJson.encodeToString(file)
    }

    /**
     * Adds the challenge from a file. Ids are kept, so importing the same file twice doesn't create
     * a copy. The creator is added as a profile that can't be logged into, so their name shows.
     * Joining is up to the user, as with any other challenge.
     */
    fun importChallenge(text: String): ChallengeImport {
        val file = decode<ChallengeFile>(text)?.takeIf { it.format == ChallengeFile.FORMAT } ?: return ChallengeImport.Invalid
        val challenge = file.challenge.copy(deleted = false)
        if (store.current.challenge(challenge.id) != null) return ChallengeImport.AlreadyThere(challenge.id)

        val tasks = file.tasks.filter { it.challengeId == challenge.id }
        store.update { state ->
            val creator = if (state.account(challenge.creatorId) != null) {
                emptyList()
            } else {
                listOf(
                    LocalAccount(
                        id = challenge.creatorId,
                        name = file.creatorName.trim().ifEmpty { "Unknown" },
                        email = "",
                        createdAt = challenge.createdAt,
                        role = Role.USER,
                        passwordHash = "",
                        salt = "",
                    ),
                )
            }
            // Drops a version of this challenge that was deleted here before.
            state.copy(
                accounts = state.accounts + creator,
                challenges = state.challenges.filterNot { it.id == challenge.id } + challenge,
                tasks = state.tasks.filterNot { it.challengeId == challenge.id } + tasks,
            )
        }
        return ChallengeImport.Imported(challenge.id)
    }

    /** All local data plus the settings as file content. */
    fun exportBackup(): String = fileJson.encodeToString(
        BackupFile(
            exportedAt = clock.nowMillis(),
            state = store.current,
            theme = preferences.theme.value,
        ),
    )

    /** Replaces everything on this device with the backup. Returns `false` (and changes nothing) for a wrong file. */
    fun importBackup(text: String): Boolean {
        val backup = decode<BackupFile>(text)?.takeIf { it.format == BackupFile.FORMAT } ?: return false
        store.update { backup.state }
        preferences.setTheme(backup.theme)
        return true
    }

    private inline fun <reified T> decode(text: String): T? =
        runCatching { AppJson.decodeFromString<T>(text) }.getOrNull()
}
