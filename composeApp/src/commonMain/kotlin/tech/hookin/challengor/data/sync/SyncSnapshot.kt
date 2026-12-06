package tech.hookin.challengor.data.sync

import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.SampleData

/**
 * One device's data in the sync folder, at "devices/<deviceId>.json". Each device writes only its own
 * file and reads all the others, so two devices never overwrite each other.
 */
@Serializable
data class SyncSnapshot(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val deviceId: String,
    val deviceName: String,
    /** E.g. "Android", "iOS", "Web", "Desktop". */
    val platform: String,
    val writtenAt: Long,
    /** Without device-local fields, see [withoutDeviceLocalFields]. */
    val state: LocalState,
    /** [LocalState.schemaVersion] of the writing app; a newer one than ours is skipped. */
    val schemaVersion: Int = state.schemaVersion,
    /**
     * An `AppTheme` name, as in backups. Never applied on other devices: [SyncEngine] reads only [state]
     * from other devices' files, so each device keeps its own theme. Don't apply it without asking the user.
     */
    val theme: String,
    val customTheme: CustomThemeColors? = null,
) {
    companion object {
        const val FORMAT = "challengor-sync-device"
        const val VERSION = 1
    }
}

/** The first fields of a [SyncSnapshot], read before the whole file to check that it can be used. */
@Serializable
internal data class SyncSnapshotHeader(
    val format: String = "",
    val version: Int = 0,
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "",
    val writtenAt: Long = 0L,
    val schemaVersion: Int = 0,
)

/** "sync.json" in the sync root; written by the first device if it's missing. */
@Serializable
data class SyncMarker(val format: String = FORMAT, val version: Int = VERSION) {
    companion object {
        const val FORMAT = "challengor-sync"
        const val VERSION = 1
        const val PATH = "sync.json"
    }
}

/** Where the files live in the sync root. */
object SyncPaths {
    const val DEVICES = "devices"
    const val MEDIA = "media"
    const val SNAPSHOT_SUFFIX = ".json"

    fun device(deviceId: String) = "$DEVICES/$deviceId$SNAPSHOT_SUFFIX"

    /**
     * The parts of a [SyncBackend] path, e.g. "devices/a.json" → ["devices", "a.json"]; "" is the root.
     * Every backend uses this, so all refuse the same paths: absolute ones, "." and "..", empty parts,
     * backslashes, colons and control characters. Throws [SyncException.Other] for a bad path.
     */
    fun segments(path: String): List<String> {
        if (path.isEmpty()) return emptyList()
        val parts = path.split('/')
        val bad = parts.any { part ->
            part.isEmpty() || part == "." || part == ".." || part.any { it == '\\' || it == ':' || it < ' ' }
        }
        if (bad) throw SyncException.Other("Bad path: $path")
        return parts
    }

    /** Files that are only half written and never listed: our own ".tmp" files and Chrome's ".crswap" files. */
    fun isTemporary(name: String): Boolean = name.endsWith(TMP_SUFFIX) || name.endsWith(".crswap")

    /** Added to a file's name while it is written, before it is moved over the real one. */
    const val TMP_SUFFIX = ".tmp"
}

/**
 * This state without the fields that only mean something on this device: the file names of photos,
 * profile pictures (bundled ones stay, they ship with the app) and exported videos. Other devices
 * never see this device's file names; they get the files through media sync.
 */
fun LocalState.withoutDeviceLocalFields(): LocalState = copy(
    accounts = accounts.map { account ->
        val avatar = account.avatar
        if (avatar?.localFile == null || SampleData.bundledAvatarPath(avatar) != null) account
        else account.copy(avatar = avatar.copy(localFile = null))
    },
    photos = photos.map { if (it.localFile == null && it.thumbnailFile == null) it else it.copy(localFile = null, thumbnailFile = null) },
    timelapses = timelapses.map { if (it.videoFile == null && it.videoFormat == null) it else it.copy(videoFile = null, videoFormat = null) },
    workTimelapses = workTimelapses.map {
        if (it.videoFile == null && it.videoFormat == null) it else it.copy(videoFile = null, videoFormat = null)
    },
)
