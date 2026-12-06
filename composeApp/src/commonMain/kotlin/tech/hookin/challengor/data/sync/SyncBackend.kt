package tech.hookin.challengor.data.sync

/**
 * Files in the sync root: a picked folder or an app folder in the cloud. Paths are relative to the
 * root and use "/", e.g. "sync.json", "devices/<id>.json" or "media/<name>". Folders are made as
 * needed. Failures are thrown as [SyncException]s.
 */
interface SyncBackend {
    /** The files directly in [folder] (no sub folders). A missing folder is empty. */
    suspend fun list(folder: String): List<RemoteEntry>

    /** The file's content, or `null` if it doesn't exist. */
    suspend fun read(path: String): ByteArray?

    /** Creates or replaces the file in one go, so a reader never sees half a file. */
    suspend fun write(path: String, bytes: ByteArray): RemoteEntry

    /** Does nothing if the file doesn't exist. */
    suspend fun delete(path: String)
}

/**
 * One file in a [SyncBackend] folder. [version] changes whenever the content does (an eTag, or the
 * change time plus size), so unchanged files needn't be read again.
 */
data class RemoteEntry(val name: String, val size: Long, val version: String)

/** Why a [SyncBackend] call failed. The engine shows it as its status and tries again later. */
sealed class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** No connection; local data stays the truth until it is back. */
    class Offline(cause: Throwable? = null) : SyncException("Offline", cause)

    /** Access needs a tap by the user again, e.g. the browser forgot the folder permission after a reload. */
    class NoPermission(message: String = "Access to the sync folder is needed again", cause: Throwable? = null) :
        SyncException(message, cause)

    /** The cloud login ran out; the user has to connect again. */
    class AuthExpired(cause: Throwable? = null) : SyncException("The login ran out, please connect again", cause)

    /** The sync root itself is gone, e.g. the folder was deleted or moved. */
    class NotFound(message: String = "The sync folder can't be found", cause: Throwable? = null) :
        SyncException(message, cause)

    class Other(message: String, cause: Throwable? = null) : SyncException(message, cause)
}
