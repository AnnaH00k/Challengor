package tech.hookin.challengor.ui.screens.profile

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.latestParticipationsOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.domain.ProgressStatus
import tech.hookin.challengor.model.ProgressPhoto

/** One tile of the profile's photo mosaic. */
sealed interface MosaicTile {
    val challengeId: String

    /** Height relative to width, so the two mosaic columns stagger naturally. */
    val aspect: Float

    /** The newest photo of a challenge, with its title on top. */
    data class Cover(
        override val challengeId: String,
        val title: String,
        val photo: ProgressPhoto,
        val label: String,
    ) : MosaicTile {
        override val aspect: Float get() = photoAspect(photo)
    }

    /** Another, untitled photo of the same challenge. */
    data class Extra(override val challengeId: String, val photo: ProgressPhoto) : MosaicTile {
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

private const val EXTRA_PHOTOS_PER_CHALLENGE = 2
private const val MAX_TILES = 30

private fun photoAspect(photo: ProgressPhoto): Float =
    if (photo.width <= 0) 1f else (photo.height.toFloat() / photo.width).coerceIn(0.75f, 1.5f)

/**
 * A Tumblr-like mix of the user's challenges, most recently active first: a titled cover per challenge
 * followed by up to [EXTRA_PHOTOS_PER_CHALLENGE] more of its newest photos. Left challenges are skipped.
 */
fun LocalState.mosaicOf(userId: String, today: LocalDate): List<MosaicTile> =
    latestParticipationsOf(userId)
        .filterNot { it.left }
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
            val newestFirst = photosOf(participation.id).reversed()
            val cover = newestFirst.firstOrNull()
                ?: return@flatMap listOf(MosaicTile.Typographic(challenge.id, challenge.title, label))
            listOf(MosaicTile.Cover(challenge.id, challenge.title, cover, label)) +
                newestFirst.drop(1).take(EXTRA_PHOTOS_PER_CHALLENGE).map { MosaicTile.Extra(challenge.id, it) }
        }
        .take(MAX_TILES)

/** Splits [tiles] over [columns] columns, always adding to the shortest one, so the columns end evenly. */
fun staggered(tiles: List<MosaicTile>, columns: Int = 2): List<List<MosaicTile>> {
    val result = List(columns) { mutableListOf<MosaicTile>() }
    val heights = FloatArray(columns)
    tiles.forEach { tile ->
        val shortest = heights.indices.minBy { heights[it] }
        result[shortest] += tile
        heights[shortest] += tile.aspect
    }
    return result
}
