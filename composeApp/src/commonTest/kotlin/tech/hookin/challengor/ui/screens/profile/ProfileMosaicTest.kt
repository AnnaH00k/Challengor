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
    fun challengeWithoutPhotosIsLeftOut() {
        challenge("Read")
        assertTrue(app.store.current.mosaicOf(me.id, clock.today()).isEmpty())
    }

    @Test
    fun oneCoverPerChallengeWithARandomPhoto() = runTest {
        val id = challenge("Walk")
        val p = participationOf(id)
        repeat(4) { app.diary.addPhoto(p.id, clock.today(), byteArrayOf((it + 1).toByte())) }
        val tiles = app.store.current.mosaicOf(me.id, clock.today())
        val cover = assertIs<MosaicTile.Cover>(tiles.single())
        assertEquals(app.store.current.photos.last().id, cover.photo.id)

        val photoIds = app.store.current.photos.map { it.id }.toSet()
        val picked = (0 until 50).map { seed -> assertIs<MosaicTile.Cover>(tiles.withRandomPhotos(seed).single()).photo.id }
        assertTrue(picked.all { it in photoIds })
        assertTrue(picked.toSet().size > 1, "different seeds pick different photos")
        assertEquals(tiles.withRandomPhotos(7), tiles.withRandomPhotos(7))
    }

    @Test
    fun recentlyPhotographedChallengeComesFirst() = runTest {
        val read = challenge("Read")
        val walk = challenge("Walk")
        app.diary.addPhoto(participationOf(read).id, clock.today(), byteArrayOf(1))
        app.diary.addPhoto(participationOf(walk).id, clock.today(), byteArrayOf(2))
        assertEquals(listOf(walk, read), app.store.current.mosaicOf(me.id, clock.today()).map { it.challengeId })
    }
}
