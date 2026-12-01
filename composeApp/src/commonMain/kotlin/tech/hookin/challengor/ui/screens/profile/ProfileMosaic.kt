package tech.hookin.challengor.ui.screens.profile

import tech.hookin.challengor.data.hasChecklist
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.latestParticipationsOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.domain.ProgressStatus
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.components.mosaic.photoAspect
import kotlin.random.Random

/** One tile of the profile's photo mosaic. */
sealed interface MosaicTile {
    val challengeId: String

    /** Height relative to width, so the two mosaic columns stagger naturally. */
    val aspect: Float

    /**
     * One of a challenge's photos, with its title on top: [photos] (oldest first, never empty) at
     * [pick]. The grid picks a random one each time it is shown, see [withRandomPhotos].
     */
    data class Cover(
        override val challengeId: String,
        val title: String,
        val photos: List<ProgressPhoto>,
        val label: String,
        val pick: Int = photos.lastIndex,
    ) : MosaicTile {
        val photo: ProgressPhoto get() = photos[pick.coerceIn(photos.indices)]
        override val aspect: Float get() = photoAspect(photo)
    }

    /** A challenge without photos: its title set as type. */
    data class Typographic(
        override val challengeId: String,
        val title: String,
        val label: String,
    ) : MosaicTile {
        override val aspect: Float get() = 1f
    }
}

/**
 * One tile per challenge the user joined or completed, most recently active first: a [MosaicTile.Cover]
 * if it has photos (its newest one until [withRandomPhotos]), else a [MosaicTile.Typographic].
 * Left challenges are skipped.
 */
fun LocalState.mosaicOf(userId: String, today: LocalDate): List<MosaicTile> =
    latestParticipationsOf(userId)
        .filter { !it.left && hasChecklist(it) }
        .sortedByDescending { p -> photosOf(p.id).lastOrNull()?.createdAt ?: p.joinedAt }
        .flatMap { participation ->
            val challenge = challenge(participation.challengeId) ?: return@flatMap emptyList()
            val progress = progressOf(participation, today)
            val label = when (progress?.status) {
                ProgressStatus.COMPLETED_SUCCESS -> "Completed"
                ProgressStatus.COMPLETED_PARTIAL -> "Finished · ${progress.percent} %"
                ProgressStatus.UPCOMING -> "Starting soon"
                else -> "${progress?.percent ?: 0} % done"
            }
            val photos = photosOf(participation.id)
            listOf(
                if (photos.isEmpty()) MosaicTile.Typographic(challenge.id, challenge.title, label)
                else MosaicTile.Cover(challenge.id, challenge.title, photos, label),
            )
        }

/**
 * Every cover with a random one of its photos. The same [seed] picks the same photos, as long as a
 * challenge's number of photos stays the same.
 */
fun List<MosaicTile>.withRandomPhotos(seed: Int): List<MosaicTile> = map { tile ->
    if (tile is MosaicTile.Cover) tile.copy(pick = Random(seed + tile.challengeId.hashCode()).nextInt(tile.photos.size)) else tile
}
