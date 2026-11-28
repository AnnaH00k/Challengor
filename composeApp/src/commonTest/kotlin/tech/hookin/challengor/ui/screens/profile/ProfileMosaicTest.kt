package tech.hookin.challengor.ui.screens.profile

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.FakePhotoStorage
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProfileMosaicTest {
    private val clock = FakeClock()
    private val app = AppContainer(MapSettings(), clock, photoStorage = FakePhotoStorage(), seedSamples = false)
    private val me = assertNotNull(app.auth.createLocalProfile("Anna"))

    private fun challenge(title: String): String {
        val draft = ChallengeDraft(
            title = title,
            topicsInput = "health",
            timing = Timing.Relative(10),
            tasks = mapOf(null to listOf(TaskDraft("Do it"))),
        )
        return assertNotNull(app.challenges.create(draft, me.id)).id
    }

    private fun participationOf(challengeId: String) = assertNotNull(app.store.current.activeParticipation(challengeId, me.id))

    @Test
    fun challengeWithoutPhotosIsTypographic() {
        val id = challenge("Read")
        val tiles = app.store.current.mosaicOf(me.id, clock.today())
        assertEquals(id, assertIs<MosaicTile.Typographic>(tiles.single()).challengeId)
    }

    @Test
    fun newestPhotoIsCoverFollowedByAtMostTwoExtras() = runTest {
        val id = challenge("Walk")
        val p = participationOf(id)
        repeat(4) { app.diary.addPhoto(p.id, clock.today(), byteArrayOf((it + 1).toByte())) }
        val tiles = app.store.current.mosaicOf(me.id, clock.today())
        assertEquals(3, tiles.size)
        val cover = assertIs<MosaicTile.Cover>(tiles.first())
        assertEquals(app.store.current.photos.last().id, cover.photo.id)
        assertTrue(tiles.drop(1).all { it is MosaicTile.Extra })
    }

    @Test
    fun recentlyPhotographedChallengeComesFirst() = runTest {
        challenge("Read")
        val walk = challenge("Walk")
        app.diary.addPhoto(participationOf(walk).id, clock.today(), byteArrayOf(1))
        assertEquals(walk, app.store.current.mosaicOf(me.id, clock.today()).first().challengeId)
    }

    @Test
    fun staggeredFillsTheShorterColumn() {
        val tall = MosaicTile.Typographic("a", "A", "")
        val columns = staggered(listOf(tall, tall, tall))
        assertEquals(listOf(2, 1), columns.map { it.size })
    }
}
