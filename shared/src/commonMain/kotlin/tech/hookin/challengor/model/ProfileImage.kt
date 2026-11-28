package tech.hookin.challengor.model

import kotlinx.serialization.Serializable

/**
 * A user's profile picture. Like [ProgressPhoto], only metadata lives in the app state and the
 * image is a file on the device; [remoteKey] stays `null` until a later sync has uploaded it.
 */
@Serializable
data class ProfileImage(
    val id: String,
    /** File name inside the app's photo folder; `null` if it isn't on this device. */
    val localFile: String?,
    val updatedAt: Long,
    val remoteKey: String? = null,
)
