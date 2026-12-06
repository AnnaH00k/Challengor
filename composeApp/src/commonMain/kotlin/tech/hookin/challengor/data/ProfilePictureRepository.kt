package tech.hookin.challengor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.newId
import tech.hookin.challengor.resources.Res

/** Setting and removing the signed-in user's profile picture. Stored like progress photos. */
class ProfilePictureRepository(
    private val store: LocalStore,
    private val photoStorage: PhotoStorage,
    private val clock: AppClock,
) {
    /** Pictures can be shown here. */
    val isSupported: Boolean get() = photoStorage.isSupported

    /** A new picture can be picked here; `false` on the web. */
    val canChange: Boolean get() = photoStorage.canCapture

    /** Replaces [userId]'s picture with [bytes]. Returns `false` if the image couldn't be read or stored. */
    suspend fun setPicture(userId: String, bytes: ByteArray): Boolean {
        if (!photoStorage.canCapture) return false
        // Finishes even if the screen closes meanwhile, so no file is left without its record.
        return withContext(NonCancellable + Dispatchers.Default) {
            if (store.current.account(userId) == null) return@withContext false
            val id = newId()
            val stored = photoStorage.save(id, bytes) ?: return@withContext false
            // Only the small version is shown, as a circle; the full-size file isn't needed.
            photoStorage.delete(stored.file)
            val previous = store.current.account(userId)?.avatar
            val picture = ProfileImage(id = id, localFile = stored.thumbnailFile, updatedAt = clock.nowMillis())
            store.update { state -> state.withAvatar(userId, picture) }
            previous?.localFile?.let { photoStorage.delete(it) }
            true
        }
    }

    /** Goes back to the initial. Keeps an empty record with a new time, so the removal can sync. */
    suspend fun removePicture(userId: String) {
        val previous = store.current.account(userId)?.avatar ?: return
        store.update { state ->
            state.withAvatar(userId, previous.copy(localFile = null, remoteKey = null, updatedAt = clock.nowMillis()))
        }
        previous.localFile?.let { photoStorage.delete(it) }
    }

    /** The picture's bytes: from the app's resources for the sample creators, otherwise from the photo folder. */
    @OptIn(ExperimentalResourceApi::class)
    suspend fun imageOf(picture: ProfileImage): ByteArray? {
        SampleData.bundledAvatarPath(picture)?.let { path -> return Res.readBytes(path) }
        return picture.localFile?.let { photoStorage.read(it) }
    }

    /**
     * Clears pictures whose file isn't on this device (e.g. after restoring a backup). The picture
     * record and its `remoteKey` stay, so media sync can download the file again.
     */
    suspend fun forgetMissingFiles() {
        if (!photoStorage.isSupported) return
        val missing = store.current.accounts.filter { account ->
            account.avatar?.localFile?.let { !photoStorage.exists(it) } == true
        }.mapTo(HashSet()) { it.id }
        if (missing.isEmpty()) return
        store.update { state ->
            state.copy(
                accounts = state.accounts.map {
                    // The file name is device-local, never synced, so no updatedAt bump.
                    if (it.id in missing) it.copy(avatar = it.avatar?.copy(localFile = null)) else it
                },
            )
        }
    }

    /** Removes the picture files of [accounts], e.g. before wiping all data. */
    suspend fun deleteFiles(accounts: List<LocalAccount>) =
        accounts.mapNotNull { it.avatar?.localFile }.forEach { photoStorage.delete(it) }

    /** Sets [userId]'s picture; the account's `updatedAt` follows the picture's time. */
    private fun LocalState.withAvatar(userId: String, picture: ProfileImage) =
        copy(accounts = accounts.map { if (it.id == userId) it.copy(avatar = picture, updatedAt = picture.updatedAt) else it })
}
