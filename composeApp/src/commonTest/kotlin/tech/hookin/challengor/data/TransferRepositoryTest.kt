package tech.hookin.challengor.data

import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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
        assertIs<ChallengeImport.Invalid>(container.transfer.importChallenge(container.transfer.exportBackup()))
        assertFalse(container.transfer.importBackup("{}"))
    }

    @Test
    fun backupReplacesAllDataAndSettings() {
        val (old, _) = containerWithChallenge()
        old.preferences.setTheme(AppTheme.LIGHT)
        val backup = old.transfer.exportBackup()

        val fresh = testContainer()
        fresh.auth.createLocalProfile("Someone else")
        assertTrue(fresh.transfer.importBackup(backup))

        assertEquals(old.store.current, fresh.store.current)
        assertEquals("Anna", fresh.auth.currentUser()?.name)
        assertEquals(AppTheme.LIGHT, fresh.preferences.theme.value)
    }
}
