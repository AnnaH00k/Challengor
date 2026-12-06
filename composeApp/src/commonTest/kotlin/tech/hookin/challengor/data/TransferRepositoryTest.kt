package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.WORK_LAPSE_START_INTERVAL_MS
import tech.hookin.challengor.model.WorkTimelapse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransferRepositoryTest {

    private fun containerWithChallenge(): Pair<AppContainer, String> {
        val container = testContainer()
        val me = container.auth.createLocalProfile("Anna")!!
        val draft = ChallengeDraft(title = "Write daily", topicsInput = "Writing", tasks = mapOf(null to listOf(TaskDraft(title = "Write"))))
        val challenge = container.challenges.create(draft, me.id)!!
        return container to challenge.id
    }

    @Test
    fun challengeFileCanBeImportedOnAnotherDevice() {
        val (sender, challengeId) = containerWithChallenge()
        val file = assertNotNull(sender.transfer.exportChallenge(challengeId))

        val receiver = testContainer()
        receiver.auth.createLocalProfile("Ben")
        val result = receiver.transfer.importChallenge(file)

        assertEquals(ChallengeImport.Imported(challengeId), result)
        val state = receiver.store.current
        assertEquals("Write daily", state.challenge(challengeId)?.title)
        assertEquals(listOf("Write"), state.tasksOf(challengeId).map { it.title })
        assertEquals("Anna", state.account(state.challenge(challengeId)!!.creatorId)?.name)
        // Importing again doesn't create a copy.
        assertEquals(ChallengeImport.AlreadyThere(challengeId), receiver.transfer.importChallenge(file))
        assertEquals(1, receiver.store.current.challenges.size)
    }

    @Test
    fun wrongFilesAreRejected() {
        val (container, _) = containerWithChallenge()
        assertIs<ChallengeImport.Invalid>(container.transfer.importChallenge("not json"))
        assertIs<BackupImport.Invalid>(container.transfer.importBackup("{}"))
        assertIs<BackupImport.Invalid>(container.transfer.importBackup("not json"))
    }

    @Test
    fun backupReplacesAllDataAndSettings() {
        val (old, _) = containerWithChallenge()
        old.preferences.setTheme(AppTheme.LIGHT)
        val backup = old.transfer.exportBackup()

        val fresh = testContainer()
        fresh.auth.createLocalProfile("Someone else")
        assertEquals(BackupImport.Restored(skipped = 0), fresh.transfer.importBackup(backup))

        assertEquals(old.store.current, fresh.store.current)
        assertEquals("Anna", fresh.auth.currentUser()?.name)
        assertEquals(AppTheme.LIGHT, fresh.preferences.theme.value)
    }

    @Test
    fun backupKeepsTheOwnThemeColours() {
        val (old, _) = containerWithChallenge()
        val colours = CustomThemeColors(page = 0xFF112233.toInt(), card = 0xFFFFEEDD.toInt(), accent = 0xFFFF0066.toInt())
        old.preferences.setCustomTheme(colours)
        old.preferences.setTheme(AppTheme.CUSTOM)
        val backup = old.transfer.exportBackup()

        val fresh = testContainer()
        assertEquals(BackupImport.Restored(skipped = 0), fresh.transfer.importBackup(backup))
        assertEquals(AppTheme.CUSTOM, fresh.preferences.theme.value)
        assertEquals(colours, fresh.preferences.customTheme.value)
    }

    @Test
    fun backupWithARemovedThemeLoadsWithTheDarkTheme() {
        val (old, _) = containerWithChallenge()
        old.preferences.setTheme(AppTheme.OCEAN)
        val backup = old.transfer.exportBackup().replace("\"OCEAN\"", "\"JUNGLE\"")
        assertTrue("JUNGLE" in backup, "the test swapped the theme")

        val fresh = testContainer()
        assertEquals(BackupImport.Restored(skipped = 0), fresh.transfer.importBackup(backup))
        assertEquals(AppTheme.DARK, fresh.preferences.theme.value)
    }

    @Test
    fun backupFromBeforeOwnThemeColoursStillLoads() {
        val (old, _) = containerWithChallenge()
        val backup = old.transfer.exportBackup().replace(Regex(""","?\s*"customTheme"\s*:\s*\{[^}]*\}"""), "")
        assertFalse("customTheme" in backup, "the test removed the field")

        val fresh = testContainer()
        assertEquals(BackupImport.Restored(skipped = 0), fresh.transfer.importBackup(backup))
        assertEquals(CustomThemeColors(), fresh.preferences.customTheme.value)
    }

    // --- Files of the wrong kind ---

    @Test
    fun backupPickedForChallengeImportIsRecognised() {
        val (container, _) = containerWithChallenge()
        val before = container.store.current

        val result = container.transfer.importChallenge(container.transfer.exportBackup())

        assertEquals(ChallengeImport.WrongKind(FileKind.BACKUP), result)
        assertEquals(before, container.store.current)
    }

    @Test
    fun challengePickedForBackupRestoreIsRecognised() {
        val (container, challengeId) = containerWithChallenge()
        val file = container.transfer.exportChallenge(challengeId)!!
        val before = container.store.current

        assertEquals(FileKind.CHALLENGE, container.transfer.detectKind(file))
        assertEquals(BackupImport.WrongKind(FileKind.CHALLENGE), container.transfer.importBackup(file))
        assertEquals(before, container.store.current)
    }

    @Test
    fun filesFromANewerAppVersionAreNotImported() {
        val (container, challengeId) = containerWithChallenge()
        val challenge = container.transfer.exportChallenge(challengeId)!!.replace("\"version\": 1", "\"version\": 99")
        val backup = container.transfer.exportBackup().replace("\"version\": 1", "\"version\": 99")

        assertEquals(ChallengeImport.TooNew(99), testContainer().transfer.importChallenge(challenge))
        assertEquals(BackupImport.TooNew(99), testContainer().transfer.importBackup(backup))
    }

    @Test
    fun oversizedFilesAreRejectedWithoutDecoding() {
        val huge = "{\"format\":\"challengor-challenge\",\"pad\":\"" + "x".repeat(ImportLimits.MAX_CHALLENGE_FILE_CHARS) + "\"}"
        assertIs<ChallengeImport.Invalid>(testContainer().transfer.importChallenge(huge))
    }

    // --- Crafted backups ---

    private fun craftedBackup(edit: (LocalState) -> LocalState): String {
        val (old, _) = containerWithChallenge()
        val file = AppJson.decodeFromString<BackupFile>(old.transfer.exportBackup())
        return AppJson.encodeToString(file.copy(state = edit(file.state)))
    }

    @Test
    fun backupCannotMakeSomeoneAdmin() {
        val backup = craftedBackup { state -> state.copy(accounts = state.accounts.map { it.copy(role = Role.ADMIN) }) }

        val fresh = testContainer()
        assertIs<BackupImport.Restored>(fresh.transfer.importBackup(backup))

        assertTrue(fresh.store.current.accounts.isNotEmpty())
        assertTrue(fresh.store.current.accounts.all { it.role == Role.USER })
    }

    @Test
    fun photoNamesThatEscapeThePhotoFolderAreDropped() {
        val backup = craftedBackup { state ->
            val participation = state.participations.firstOrNull()
                ?: error("the test challenge should have a participation")
            fun photo(id: String, file: String) = ProgressPhoto(
                id = id, participationId = participation.id, date = participation.startDate,
                localFile = file, thumbnailFile = null, width = 1, height = 1, createdAt = 0, updatedAt = 0,
            )
            state.copy(
                photos = listOf(
                    photo("good", "good.jpg"),
                    photo("evil", "../../shared_prefs/app_prefs.xml"),
                    photo("abs", "/etc/passwd"),
                ),
                accounts = state.accounts.map { it.copy(avatar = ProfileImage(id = "a", localFile = "../x.jpg", updatedAt = 0)) },
            )
        }

        val fresh = testContainer()
        val result = assertIs<BackupImport.Restored>(fresh.transfer.importBackup(backup))

        assertEquals(listOf("good"), fresh.store.current.photos.map { it.id })
        assertTrue(fresh.store.current.accounts.all { it.avatar == null })
        assertEquals(2, result.skipped)
    }

    @Test
    fun orphanedEntriesAndUnknownCurrentUserAreDropped() {
        val backup = craftedBackup { state ->
            val task = state.tasks.first()
            state.copy(
                tasks = state.tasks + task.copy(id = "orphan-task", challengeId = "no-such-challenge"),
                notes = state.notes + DayNote(participationId = "no-such-participation", date = LocalDate(2026, 1, 1), text = "hi", updatedAt = 0),
                currentUserId = "nobody",
            )
        }

        val fresh = testContainer()
        assertIs<BackupImport.Restored>(fresh.transfer.importBackup(backup))

        assertTrue(fresh.store.current.tasks.none { it.id == "orphan-task" })
        assertTrue(fresh.store.current.notes.none { it.participationId == "no-such-participation" })
        assertNull(fresh.store.current.currentUserId)
    }

    @Test
    fun workTimelapsesAreCheckedAndCountAsFinished() {
        val backup = craftedBackup { state ->
            val participation = state.participations.first()
            val task = state.tasks.first()
            fun work(id: String, participationId: String = participation.id, taskId: String = task.id) = WorkTimelapse(
                id = id, participationId = participationId, taskId = taskId, date = participation.startDate,
                camera = CameraFacing.FRONT, frameCount = 5_000, captureIntervalMs = -1, startedAt = 0, recordedMs = -5,
                videoFile = "../../shared_prefs/app_prefs.xml",
            )
            state.copy(
                workTimelapses = listOf(
                    work("good"),
                    work("../evil"),
                    work("orphan", participationId = "no-such-participation"),
                    work("no-task", taskId = "no-such-task"),
                ),
            )
        }

        val fresh = testContainer()
        val result = assertIs<BackupImport.Restored>(fresh.transfer.importBackup(backup))

        val kept = fresh.store.current.workTimelapses.single()
        assertEquals("good", kept.id)
        assertTrue(kept.finished, "a backup can't go on recording here")
        assertNull(kept.videoFile)
        assertEquals(WORK_LAPSE_MAX_FRAMES, kept.frameCount)
        assertEquals(WORK_LAPSE_START_INTERVAL_MS, kept.captureIntervalMs)
        assertEquals(0, kept.recordedMs)
        assertEquals(3, result.skipped)
    }

    @Test
    fun backupWithTooManyWorkTimelapsesIsRefused() {
        val backup = craftedBackup { state ->
            val p = state.participations.first()
            val one = WorkTimelapse(id = "w", participationId = p.id, taskId = state.tasks.first().id, date = p.startDate, camera = CameraFacing.BACK, startedAt = 0)
            state.copy(workTimelapses = List(ImportLimits.MAX_WORK_TIMELAPSES + 1) { one.copy(id = "w$it") })
        }
        assertIs<BackupImport.Invalid>(testContainer().transfer.importBackup(backup))
    }

    // --- Crafted challenge files ---

    @Test
    fun challengeFileCannotPoseAsALocalUsersChallenge() {
        val receiver = testContainer()
        val me = receiver.auth.createLocalProfile("Ben")!!
        val (sender, challengeId) = containerWithChallenge()
        val file = AppJson.decodeFromString<ChallengeFile>(sender.transfer.exportChallenge(challengeId)!!)
        val forged = AppJson.encodeToString(file.copy(challenge = file.challenge.copy(creatorId = me.id)))

        assertEquals(ChallengeImport.Imported(challengeId), receiver.transfer.importChallenge(forged))

        val creatorId = receiver.store.current.challenge(challengeId)!!.creatorId
        assertNotEquals(me.id, creatorId)
        assertEquals(true, receiver.store.current.account(creatorId)?.imported)
    }

    @Test
    fun challengeTextsAreCappedAndIdsChecked() {
        val (sender, challengeId) = containerWithChallenge()
        val file = AppJson.decodeFromString<ChallengeFile>(sender.transfer.exportChallenge(challengeId)!!)
        val long = AppJson.encodeToString(file.copy(challenge = file.challenge.copy(title = "x".repeat(10_000) + "\u0000")))
        val badId = AppJson.encodeToString(file.copy(challenge = file.challenge.copy(id = "../evil")))

        val receiver = testContainer()
        assertIs<ChallengeImport.Imported>(receiver.transfer.importChallenge(long))
        assertEquals(ImportLimits.MAX_TITLE_LENGTH, receiver.store.current.challenge(challengeId)!!.title.length)
        assertIs<ChallengeImport.Invalid>(testContainer().transfer.importChallenge(badId))
    }

    @Test
    fun photoFileNamesOnlyAllowWhatStorageWrites() {
        assertTrue(PhotoFileNames.isSafe("0b7c1f2e-1d2a-4c3b-9e8f-123456789abc.jpg"))
        assertTrue(PhotoFileNames.isSafe("demo-photo-3-thumb.jpg"))
        assertTrue(PhotoFileNames.isSafe("timelapse-1.mp4"))
        assertFalse(PhotoFileNames.isSafe("../a.jpg"))
        assertFalse(PhotoFileNames.isSafe("/abs/a.jpg"))
        assertFalse(PhotoFileNames.isSafe("a.jpg/../../b.jpg"))
        assertFalse(PhotoFileNames.isSafe("a.png"))
        assertFalse(PhotoFileNames.isSafe(""))
    }

    @Test
    fun aChallengeImportedAgainAfterDeletingGetsANewChangeTime() {
        val (sender, challengeId) = containerWithChallenge()
        val file = assertNotNull(sender.transfer.exportChallenge(challengeId))
        val sent = assertNotNull(sender.store.current.challenge(challengeId)).updatedAt

        val clock = FakeClock()
        clock.advanceDays(1)
        val receiver = testContainer(clock = clock)
        receiver.auth.createLocalProfile("Ben")
        receiver.transfer.importChallenge(file)
        val first = assertNotNull(receiver.store.current.challenge(challengeId)).updatedAt
        assertTrue(first > sent)

        // Deleted here, then imported again: the revived copy is newer than the deletion.
        receiver.store.update { s ->
            s.copy(challenges = s.challenges.map { if (it.id == challengeId) it.copy(deleted = true, updatedAt = clock.nowMillis()) else it })
        }
        val deletedAt = receiver.store.current.challenges.single { it.id == challengeId }.updatedAt
        assertEquals(ChallengeImport.Imported(challengeId), receiver.transfer.importChallenge(file))
        assertTrue(assertNotNull(receiver.store.current.challenge(challengeId)).updatedAt > deletedAt)
    }
}
