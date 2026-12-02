package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Timing
import androidx.compose.ui.graphics.Color
import tech.hookin.challengor.ui.theme.ChallengePalette
import tech.hookin.challengor.ui.theme.challengeColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ChallengeColorsTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val app = testContainer(clock = clock)
    private val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))

    private fun challenge(title: String): Challenge = assertNotNull(
        app.challenges.create(
            ChallengeDraft(title = title, topicsInput = "Sport", timing = Timing.Relative(5), tasks = mapOf(null to listOf(TaskDraft(title)))),
            anna.id,
        ),
    )

    private fun colors() = app.store.current.challengeColorsOf(anna.id)

    @Test
    fun paletteMatchesTheColourCount() {
        assertEquals(CHALLENGE_COLOR_COUNT, ChallengePalette.size)
    }

    @Test
    fun automaticColoursFollowTheJoinOrderAndDiffer() {
        val run = challenge("Run")
        val read = challenge("Read")
        val write = challenge("Write")
        assertEquals(mapOf(run.id to 0, read.id to 1, write.id to 2), colors())
    }

    @Test
    fun aPickedColourWinsAndAutomaticOnesSkipIt() {
        val run = challenge("Run")
        val read = challenge("Read")
        app.challenges.setColor(anna.id, read.id, 0)
        assertEquals(mapOf(read.id to 0, run.id to 1), colors())
    }

    @Test
    fun automaticAgainResetsTheColour() {
        val run = challenge("Run")
        app.challenges.setColor(anna.id, run.id, 5)
        assertEquals(5, colors()[run.id])
        app.challenges.setColor(anna.id, run.id, null)
        assertEquals(0, colors()[run.id])
    }

    @Test
    fun coloursRepeatOnceAllAreTaken() {
        val all = List(CHALLENGE_COLOR_COUNT + 2) { challenge("C$it") }
        val map = colors()
        assertEquals(CHALLENGE_COLOR_COUNT, all.take(CHALLENGE_COLOR_COUNT).map { map.getValue(it.id) }.toSet().size)
        assertEquals(0, map.getValue(all[CHALLENGE_COLOR_COUNT].id))
    }

    @Test
    fun aCustomColourIsKeptAsItIs() {
        val run = challenge("Run")
        val read = challenge("Read")
        val custom = 0xFF3F6C9E.toInt()
        app.challenges.setColor(anna.id, run.id, custom)
        assertEquals(mapOf(run.id to custom, read.id to 0), colors())
        assertEquals(Color(0xFF3F6C9E), challengeColor(custom))
    }
}
