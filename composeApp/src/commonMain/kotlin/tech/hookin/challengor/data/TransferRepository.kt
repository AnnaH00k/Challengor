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
    val version: Int = VERSION,
    val challenge: Challenge,
    val tasks: List<TaskTemplate>,
    val creatorName: String,
) {
    companion object {
        const val FORMAT = "challengor-challenge"
        const val VERSION = 1
    }
}

/** Everything stored on this device, so it can be moved to another device. */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long,
    val state: LocalState,
    /** An [AppTheme] name, kept as text so a theme removed since then can't make the backup unreadable. */
    val theme: String,
    /** The own colours of [AppTheme.CUSTOM]; missing in backups from before custom themes. */
    val customTheme: CustomThemeColors? = null,
) {
    companion object {
        const val FORMAT = "challengor-backup"
        const val VERSION = 1
    }
}

sealed interface ChallengeImport {
    data class Imported(val challengeId: String) : ChallengeImport

    /** The challenge is already on this device; nothing changed. */
    data class AlreadyThere(val challengeId: String) : ChallengeImport

    /** The file is a Challengor file of another kind, e.g. a backup. Nothing changed. */
    data class WrongKind(val detected: FileKind) : ChallengeImport

    /** Made by a newer app version; nothing changed. */
    data class TooNew(val version: Int) : ChallengeImport

    /** Not a usable challenge file; nothing changed. [reasons] may be empty. */
    data class Invalid(val reasons: List<String> = emptyList()) : ChallengeImport
}

sealed interface BackupImport {
    /** The backup replaced this device's data. [skipped] broken or unsafe entries were left out. */
    data class Restored(val skipped: Int) : BackupImport

    /** The file is a Challengor file of another kind, e.g. a single challenge. Nothing changed. */
    data class WrongKind(val detected: FileKind) : BackupImport

    /** Made by a newer app version; nothing changed. */
    data class TooNew(val version: Int) : BackupImport

    /** Not a usable backup; nothing changed. [reasons] may be empty. */
    data class Invalid(val reasons: List<String> = emptyList()) : BackupImport
}

/** Exports and imports challenge files and full backups. Stand-in for sync until the server exists. */
class TransferRepository(
    private val store: LocalStore,
    private val preferences: AppPreferences,
    private val clock: AppClock,
    /** How roles are given out; never taken from an imported file. */
    private val roleFor: (email: String) -> Role = AuthRepository::roleFor,
) {
    private val fileJson = Json(AppJson) { prettyPrint = true }

    /**
     * The challenge with its current tasks as file content, or `null` if it doesn't exist.
     * The personal everyday tasks are private, so they can't be exported this way.
     */
    fun exportChallenge(challengeId: String): String? {
        val state = store.current
        val challenge = state.challenge(challengeId)?.takeIf { !it.personal } ?: return null
        val file = ChallengeFile(
            challenge = challenge,
            tasks = state.tasksOf(challengeId),
            creatorName = state.account(challenge.creatorId)?.name ?: "Unknown",
        )
        return fileJson.encodeToString(file)
    }

    /** What kind of Challengor file [text] is, without importing anything. */
    fun detectKind(text: String): FileKind = readHeader(text).kind

    /**
     * Adds the challenge from a file. Ids are kept, so importing the same file twice doesn't create
     * a copy. The creator is added as a profile that can't be logged into, so their name shows.
     * Joining is up to the user, as with any other challenge.
     *
     * The file is checked before anything is stored: its kind and version, the size, ids and texts.
     * A challenge only gets attached to a creator profile from an earlier import, never to an account
     * used on this device, so a file can't pose as the user's own challenge.
     */
    fun importChallenge(text: String): ChallengeImport {
        if (text.length > ImportLimits.MAX_CHALLENGE_FILE_CHARS) {
            return ChallengeImport.Invalid(listOf("The file is too large for a challenge."))
        }
        val header = readHeader(text)
        when {
            header.kind == FileKind.BACKUP -> return ChallengeImport.WrongKind(FileKind.BACKUP)
            header.kind != FileKind.CHALLENGE -> return ChallengeImport.Invalid()
            (header.version ?: 1) > ChallengeFile.VERSION -> return ChallengeImport.TooNew(header.version ?: 1)
        }
        val file = decode<ChallengeFile>(text) ?: return ChallengeImport.Invalid(listOf("The file is damaged."))
        val problems = file.challenge.problems().toMutableList()
        if (file.tasks.size > ImportLimits.MAX_TASKS_PER_CHALLENGE) problems += "The challenge has too many tasks."
        if (file.challenge.personal) problems += "Personal everyday tasks can't be imported as a challenge."
        if (problems.isNotEmpty()) return ChallengeImport.Invalid(problems)

        if (store.current.challenge(file.challenge.id) != null) return ChallengeImport.AlreadyThere(file.challenge.id)

        val localCreator = store.current.account(file.challenge.creatorId)
        // Only reuse a creator profile from an earlier import, never one somebody uses on this device.
        val creatorId = if (localCreator == null || localCreator.imported) {
            file.challenge.creatorId
        } else {
            "imported-${file.challenge.id}".take(ImportLimits.MAX_ID_LENGTH)
        }
        val now = clock.nowMillis()
        // A new creator or a revived challenge is a change made here, so it gets a new time.
        val challenge = file.challenge.cleaned().copy(creatorId = creatorId, deleted = false, updatedAt = now)
        val tasks = file.tasks
            .filter { it.challengeId == challenge.id && isSafeId(it.id) && it.dayIndex.let { day -> day == null || day >= 0 } }
            .distinctBy { it.id }
            .map { it.cleaned() }
        store.update { state ->
            val creator = if (state.account(creatorId) != null) {
                emptyList()
            } else {
                listOf(
                    LocalAccount(
                        id = creatorId,
                        name = cleanText(file.creatorName, ImportLimits.MAX_NAME_LENGTH).trim().ifEmpty { "Unknown" },
                        email = "",
                        createdAt = challenge.createdAt,
                        role = Role.USER,
                        passwordHash = "",
                        salt = "",
                        imported = true,
                        updatedAt = now,
                    ),
                )
            }
            state.copy(
                accounts = state.accounts + creator,
                // Drops a version of this challenge that was deleted here before.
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
            theme = preferences.theme.value.name,
            customTheme = preferences.customTheme.value,
        ),
    )

    /**
     * Replaces everything on this device with the backup, after checking it: kind, version, size,
     * and every entry (see [sanitizeBackupState]). Changes nothing unless it returns [BackupImport.Restored].
     */
    fun importBackup(text: String): BackupImport {
        val (backup, sanitized) = when (val checked = checkBackup(text)) {
            is CheckedBackup.Usable -> checked.backup to checked.sanitized
            is CheckedBackup.Unusable -> return checked.result
        }
        // An older backup is upgraded like stored data; the weekly-freeze cutover can't lie in the future.
        val today = clock.today()
        // Everyday tasks are gone: whatever schema the backup has, their time becomes unassigned.
        val now = clock.nowMillis()
        val restored = LocalStore.migrate(sanitized.state, today, now).withoutPersonalChallenges(now)
        store.update { restored.copy(adFreezesSince = restored.adFreezesSince?.let { minOf(it, today) }) }
        backup.customTheme?.let(preferences::setCustomTheme)
        preferences.setTheme(AppTheme.entries.find { it.name == backup.theme } ?: AppTheme.DARK)
        return BackupImport.Restored(sanitized.skipped)
    }

    /** Checks [text] like [importBackup] does, without changing anything; `null` = it can be restored. */
    fun backupProblem(text: String): BackupImport? = (checkBackup(text) as? CheckedBackup.Unusable)?.result

    private sealed interface CheckedBackup {
        class Usable(val backup: BackupFile, val sanitized: SanitizedState) : CheckedBackup
        class Unusable(val result: BackupImport) : CheckedBackup
    }

    private fun checkBackup(text: String): CheckedBackup {
        fun unusable(result: BackupImport) = CheckedBackup.Unusable(result)
        if (text.length > ImportLimits.MAX_BACKUP_FILE_CHARS) {
            return unusable(BackupImport.Invalid(listOf("The file is too large for a backup.")))
        }
        val header = readHeader(text)
        when {
            header.kind == FileKind.CHALLENGE -> return unusable(BackupImport.WrongKind(FileKind.CHALLENGE))
            header.kind != FileKind.BACKUP -> return unusable(BackupImport.Invalid())
            (header.version ?: 1) > BackupFile.VERSION -> return unusable(BackupImport.TooNew(header.version ?: 1))
        }
        val backup = decode<BackupFile>(text) ?: return unusable(BackupImport.Invalid(listOf("The file is damaged.")))
        val reasons = mutableListOf<String>()
        val sanitized = sanitizeBackupState(backup.state, roleFor, reasons) ?: return unusable(BackupImport.Invalid(reasons))
        return CheckedBackup.Usable(backup, sanitized)
    }

    private inline fun <reified T> decode(text: String): T? =
        runCatching { AppJson.decodeFromString<T>(text) }.getOrNull()
}
