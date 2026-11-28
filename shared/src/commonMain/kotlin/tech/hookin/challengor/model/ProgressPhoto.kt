package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A progress picture of one challenge day. Only the metadata lives in the app state;
 * the image bytes are files on the device (see `PhotoStorage` in the app).
 *
 * Ready for sync: [id] is generated on the device, and [remoteKey] stays `null` until the
 * photo has been uploaded, so a later sync knows exactly which files still need to go up.
 */
@Serializable
data class ProgressPhoto(
    val id: String,
    val participationId: String,
    val date: LocalDate,
    /** File name of the full image inside the app's photo folder; `null` if it only exists remotely. */
    val localFile: String?,
    /** File name of the small preview image inside the app's photo folder. */
    val thumbnailFile: String?,
    val width: Int,
    val height: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** Where the photo is stored on the server once uploaded; `null` = only on this device. */
    val remoteKey: String? = null,
    val deleted: Boolean = false,
)

/** At most this many photos per challenge day, so days stay focused and storage small. */
const val MAX_PHOTOS_PER_DAY = 4
