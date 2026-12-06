@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kotlincrypto.hash.sha2.SHA256
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileCoordinatorWritingForDeleting
import platform.Foundation.NSFileCoordinatorWritingForReplacing
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileNoSuchFileError
import platform.Foundation.NSFileReadNoPermissionError
import platform.Foundation.NSFileReadNoSuchFileError
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSFileWriteNoPermissionError
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLBookmarkCreationMinimalBookmark
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSUserDefaults
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.darwin.NSObject
import platform.posix.memcpy

// Folder sync on iOS: the user picks a folder in the Files picker (on the phone, in iCloud Drive or
// in the OneDrive or Google Drive app). SyncLink.token is a bookmark of it, in base64, so the app can
// open it again after a restart. Every access is coordinated, which also downloads cloud files.

/** A folder picked in the Files picker. */
object IosFolderProvider : SyncProvider {
    override val kind = SyncProviderKind.FOLDER
    override val isSupported = true
    override val displayName = "Folder"

    override suspend fun open(link: SyncLink): SyncBackend = withContext(Dispatchers.IO) {
        IosFolderSyncBackend(Bookmarks.resolve(link.token)).also { it.checkRoot() }
    }
}

/** "Choose folder": the Files folder picker. */
object IosFolderConnector : SyncConnector {
    override val kind = SyncProviderKind.FOLDER
    override val label = "Choose folder"

    @Composable
    override fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit {
        val currentOnLinked by rememberUpdatedState(onLinked)
        val scope = rememberCoroutineScope()
        // The picker only keeps a weak reference to its delegate, so it is remembered here.
        val delegate = remember {
            FolderPickerDelegate { url ->
                if (url == null) {
                    currentOnLinked(null)
                } else {
                    scope.launch { currentOnLinked(withContext(Dispatchers.IO) { Bookmarks.linkFor(url) }) }
                }
            }
        }
        return {
            val top = topViewController()
            if (top == null) {
                currentOnLinked(null)
            } else {
                val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))
                picker.delegate = delegate
                picker.allowsMultipleSelection = false
                top.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

private class FolderPickerDelegate(private val onPicked: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onPicked(null)
    }
}

/** The front-most view controller of the key window, to present the picker from. */
private fun topViewController(): UIViewController? {
    val windows = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }
    var top = (windows.firstOrNull { it.keyWindow } ?: windows.firstOrNull())?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

/**
 * Bookmarks of picked folders. iOS may mark a bookmark as stale (e.g. after the folder moved); a
 * fresh one is then kept in the user defaults under the old token, since the link itself can't change.
 */
private object Bookmarks {
    private const val REFRESHED_PREFIX = "sync_bookmark_refreshed_"

    fun linkFor(url: NSURL): SyncLink? {
        val scoped = url.startAccessingSecurityScopedResource()
        try {
            val bookmark = create(url) ?: return null
            return SyncLink(SyncProviderKind.FOLDER, bookmark.base64EncodedStringWithOptions(0u), url.lastPathComponent ?: "Folder")
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
    }

    fun resolve(token: String): NSURL {
        val defaults = NSUserDefaults.standardUserDefaults
        val refreshedKey = REFRESHED_PREFIX + sha256(token)
        val current = defaults.stringForKey(refreshedKey) ?: token
        val data = NSData.create(base64EncodedString = current, options = 0u)
            ?: throw SyncException.NotFound("The sync folder link is broken, please connect again")
        memScoped {
            val stale = alloc<BooleanVar>()
            val error = alloc<ObjCObjectVar<NSError?>>()
            val url = NSURL.URLByResolvingBookmarkData(
                data, options = 0u, relativeToURL = null, bookmarkDataIsStale = stale.ptr, error = error.ptr,
            ) ?: throw SyncException.NotFound()
            if (stale.value) {
                val scoped = url.startAccessingSecurityScopedResource()
                try {
                    // If this fails, the old bookmark still works for now.
                    create(url)?.let { defaults.setObject(it.base64EncodedStringWithOptions(0u), refreshedKey) }
                } finally {
                    if (scoped) url.stopAccessingSecurityScopedResource()
                }
            }
            return url
        }
    }

    private fun create(url: NSURL): NSData? = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        url.bookmarkDataWithOptions(NSURLBookmarkCreationMinimalBookmark, null, null, error.ptr)
            ?: url.bookmarkDataWithOptions(0u, null, null, error.ptr)
    }

    private fun sha256(text: String): String =
        SHA256().digest(text.encodeToByteArray()).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

/**
 * [SyncBackend] on a picked folder. Each call opens the folder's security scope and uses
 * [NSFileCoordinator], so cloud apps see the change and not-yet-downloaded files are fetched. Writes
 * are atomic (written to a temporary file, then swapped in). The version is the change time plus size.
 */
class IosFolderSyncBackend(private val root: NSURL) : SyncBackend {
    private val files get() = NSFileManager.defaultManager

    /** Throws [SyncException.NotFound] or [SyncException.NoPermission] if the folder can't be used. */
    fun checkRoot() = access { }

    override suspend fun list(folder: String): List<RemoteEntry> = io {
        val dir = resolve(folder)
        val names = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            files.contentsOfDirectoryAtPath(dir.pathOrThrow(), error.ptr)
        } ?: return@io emptyList()
        names.filterIsInstance<String>()
            .mapNotNull { name ->
                // iCloud shows files that aren't downloaded as ".<name>.icloud".
                val shown = when {
                    name.startsWith(".") && name.endsWith(ICLOUD_SUFFIX) ->
                        name.removePrefix(".").removeSuffix(ICLOUD_SUFFIX).takeIf { it.isNotEmpty() }
                    name.startsWith(".") -> null
                    else -> name
                }
                if (shown == null || SyncPaths.isTemporary(shown)) return@mapNotNull null
                val info = info(dir.child(name).pathOrThrow()) ?: return@mapNotNull null
                Triple(shown, name == shown, info)
            }
            .groupBy { it.first }
            // A downloaded file wins over its placeholder.
            .map { (_, same) -> same.firstOrNull { it.second } ?: same.first() }
            .sortedBy { it.first }
            .map { (name, _, info) -> RemoteEntry(name, info.size, info.version) }
    }

    override suspend fun read(path: String): ByteArray? = io {
        val parts = SyncPaths.segments(path)
        if (parts.isEmpty()) return@io null
        val target = resolve(path)
        val placeholder = resolve(parts.dropLast(1).joinToString("/")).child(".${parts.last()}$ICLOUD_SUFFIX")
        if (!exists(target) && !exists(placeholder)) return@io null
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val readError = alloc<ObjCObjectVar<NSError?>>()
            var data: NSData? = null
            NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(target, 0u, error.ptr) { url ->
                data = NSData.dataWithContentsOfURL(url ?: target, 0u, readError.ptr)
            }
            data?.toByteArray() ?: run {
                val problem = error.value ?: readError.value
                when {
                    problem == null || problem.isMissing() -> if (exists(target)) throw SyncException.Offline() else null
                    problem.isNoPermission() -> throw SyncException.NoPermission()
                    // E.g. a cloud file that can't be downloaded right now.
                    else -> throw SyncException.Offline()
                }
            }
        }
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry = io {
        val parts = SyncPaths.segments(path)
        if (parts.isEmpty()) throw SyncException.Other("Bad path: $path")
        val target = resolve(path)
        val dir = resolve(parts.dropLast(1).joinToString("/"))
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            if (!files.createDirectoryAtURL(dir, withIntermediateDirectories = true, attributes = null, error = error.ptr)) {
                throw error.value.toSyncException("Can't make the folder for $path")
            }
        }
        val before = info(target.pathOrThrow())
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val writeError = alloc<ObjCObjectVar<NSError?>>()
            var written = false
            NSFileCoordinator(filePresenter = null)
                .coordinateWritingItemAtURL(target, NSFileCoordinatorWritingForReplacing, error.ptr) { url ->
                    written = bytes.toNSData().writeToURL(url ?: target, NSDataWritingAtomic, writeError.ptr)
                }
            if (!written) throw (error.value ?: writeError.value).toSyncException("Can't write $path")
        }
        var after = info(target.pathOrThrow()) ?: throw SyncException.Other("$path is gone after writing it")
        // File systems with coarse times could keep the old time, so the version wouldn't change.
        if (before != null && after.modified <= before.modified) {
            val newer = NSDate.dateWithTimeIntervalSince1970((before.modified + 2_000) / 1000.0)
            files.setAttributes(mapOf<Any?, Any?>(NSFileModificationDate to newer), target.pathOrThrow(), null)
            after = info(target.pathOrThrow()) ?: after
        }
        RemoteEntry(parts.last(), after.size, after.version)
    }

    override suspend fun delete(path: String) {
        io {
            val target = resolve(path)
            if (!exists(target)) return@io
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                val removeError = alloc<ObjCObjectVar<NSError?>>()
                var removed = false
                NSFileCoordinator(filePresenter = null)
                    .coordinateWritingItemAtURL(target, NSFileCoordinatorWritingForDeleting, error.ptr) { url ->
                        removed = files.removeItemAtURL(url ?: target, removeError.ptr)
                    }
                val problem = error.value ?: removeError.value
                if (!removed && problem != null && !problem.isMissing()) throw problem.toSyncException("Can't delete $path")
            }
        }
    }

    private class Info(val size: Long, val modified: Long) {
        val version get() = "$modified-$size"
    }

    /** Size and change time of the regular file at [path]; `null` if there is none. */
    private fun info(path: String): Info? {
        val attributes = files.attributesOfItemAtPath(path, null) ?: return null
        if (attributes[NSFileType] != NSFileTypeRegular) return null
        val size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
        val modified = (attributes[NSFileModificationDate] as? NSDate)?.let { (it.timeIntervalSince1970 * 1000).toLong() } ?: 0L
        return Info(size, modified)
    }

    private fun exists(url: NSURL): Boolean = url.path?.let { files.fileExistsAtPath(it) } ?: false

    private fun resolve(path: String): NSURL = SyncPaths.segments(path).fold(root) { dir, part -> dir.child(part) }

    private fun NSURL.child(name: String): NSURL =
        URLByAppendingPathComponent(name) ?: throw SyncException.Other("Bad path: $name")

    private fun NSURL.pathOrThrow(): String = path ?: throw SyncException.Other("Bad path")

    /** Runs [block] on the IO threads inside the folder's security scope. */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { access(block) }

    private fun <T> access(block: () -> T): T {
        val scoped = root.startAccessingSecurityScopedResource()
        try {
            val isDir = memScoped {
                val dir = alloc<BooleanVar>()
                val there = files.fileExistsAtPath(root.pathOrThrow(), dir.ptr)
                if (there) dir.value else null
            }
            when (isDir) {
                null -> throw if (scoped) SyncException.NotFound() else SyncException.NoPermission("Access to the sync folder was lost, please connect again")
                false -> throw SyncException.NotFound()
                true -> return block()
            }
        } finally {
            if (scoped) root.stopAccessingSecurityScopedResource()
        }
    }

    private companion object {
        const val ICLOUD_SUFFIX = ".icloud"
    }
}

private fun NSError.isMissing() = domain == NSCocoaErrorDomain &&
    (code == NSFileReadNoSuchFileError.toLong() || code == NSFileNoSuchFileError.toLong())

private fun NSError.isNoPermission() = domain == NSCocoaErrorDomain &&
    (code == NSFileReadNoPermissionError.toLong() || code == NSFileWriteNoPermissionError.toLong())

private fun NSError?.toSyncException(what: String): SyncException = when {
    this == null -> SyncException.Other(what)
    isNoPermission() -> SyncException.NoPermission()
    domain == NSURLErrorDomain -> SyncException.Offline()
    else -> SyncException.Other("$what: $localizedDescription")
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.convert()) }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), this.bytes, length) }
    return bytes
}
