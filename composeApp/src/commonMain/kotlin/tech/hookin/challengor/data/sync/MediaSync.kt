package tech.hookin.challengor.data.sync

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.AppJson
import tech.hookin.challengor.data.LocalAccount
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.PhotoFileNames
import tech.hookin.challengor.data.PhotoStorage
import tech.hookin.challengor.data.SampleData
import tech.hookin.challengor.data.TimelapseRepository
import tech.hookin.challengor.data.WorkLapseRepository
import tech.hookin.challengor.data.WorkLapseStorage
import kotlin.time.TimeSource

/**
 * Remote keys of media files: `media/<file name>` in the sync root, where the name is a safe photo
 * file name (see [PhotoFileNames]). A record's `remoteKey` says its file is in the sync folder.
 */
object MediaKeys {
    const val PREFIX = SyncPaths.MEDIA + "/"

    fun of(name: String): String = PREFIX + name

    /** The file name of [key], or `null` if it isn't a safe media key. */
    fun nameOf(key: String?): String? =
        key?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf(PhotoFileNames::isSafe)

    /** [key] if it is a safe media key, else `null`; for imported and synced data. */
    fun cleaned(key: String?): String? = key?.takeIf { nameOf(it) != null }

    /** A progress photo's files in the sync folder: the full image and its preview. */
    fun photoName(photoId: String): String = "$photoId.jpg"

    fun photoThumbnailName(photoId: String): String = "$photoId-thumb.jpg"
}

/** How much one media run may do, so a big library never holds up the text sync for long. */
data class MediaSyncLimits(
    /** Bigger files are skipped and counted in [MediaSyncResult.tooLarge]. */
    val maxFileBytes: Long = 200L * MB,
    /** No new file is started once this much was moved in a run (one file may go past it). */
    val maxRunBytes: Long = 50L * MB,
    val maxRunFiles: Int = 30,
    /** No new file is started after this long. */
    val maxRunMillis: Long = 60_000L,
    /** Files no record points to are deleted only after this long, so a device still uploading isn't raced. */
    val orphanAgeMillis: Long = 86_400_000L,
    val maxDeletesPerRun: Int = 100,
) {
    companion object {
        const val MB = 1024L * 1024L
    }
}

/** What the last media run did. [more] = it stopped at a limit and goes on in the next sync. */
data class MediaSyncResult(
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val deleted: Int = 0,
    val failed: Int = 0,
    val tooLarge: Int = 0,
    val more: Boolean = false,
)

/**
 * "Text + photos & videos": after each sync, moves the files of progress photos (full image and
 * preview), profile pictures, collage videos and finished work timelapse videos through the sync
 * folder's `media/` folder.
 *
 * - Upload: a file that is here but not in `media/` goes up; then the record gets its `remoteKey`
 *   (with a new `updatedAt`, so other devices learn about it). Records that have it already are left alone.
 * - Download: a record with a `remoteKey` and no file here gets it; only the device-local file name
 *   fields change, without a new `updatedAt`. Previews first, then full images, videos last.
 * - Delete: a deleted record's remote files are removed and its `remoteKey` cleared. Files no record
 *   points to are removed once they've been seen like that for [MediaSyncLimits.orphanAgeMillis],
 *   and only when every device's data was read in this sync.
 *
 * One file at a time and at most [MediaSyncLimits] per run; the rest follows in later syncs.
 * Single failures are counted and skipped; a lost connection or login stops the run.
 */
class MediaSync(
    private val settings: Settings,
    private val photoStorage: PhotoStorage,
    private val workLapseStorage: WorkLapseStorage,
    /** Collage videos are only worth downloading where videos can be exported (they're reused then). */
    private val downloadTimelapseVideos: Boolean,
    private val limits: MediaSyncLimits = MediaSyncLimits(),
) : SyncExtension {
    override val handlesMedia: Boolean = true

    /** The result of the last run, `null` before the first. */
    var lastResult: MediaSyncResult? = null
        private set

    /** Names found too big this session, so they aren't read again every sync. */
    private val tooLargeNames = HashSet<String>()

    override suspend fun afterSync(context: SyncContext) {
        if (!context.mediaEnabled) return
        if (!photoStorage.isSupported && !workLapseStorage.isSupported) return
        val run = Run(context)
        try {
            run.go()
        } finally {
            lastResult = run.result()
            context.reportProgress(null)
        }
    }

    private inner class Run(private val ctx: SyncContext) {
        private val backend = ctx.backend
        private val started = TimeSource.Monotonic.markNow()
        private var files = 0
        private var bytes = 0L
        private var uploaded = 0
        private var downloaded = 0
        private var deleted = 0
        private var failed = 0
        private var tooLarge = 0
        private var stoppedAtLimit = false

        // What to write into the store at the end, in one update.
        private val photoKeys = HashMap<String, Long>()
        private val avatarKeys = HashMap<String, AvatarKey>()
        private val timelapseKeys = HashMap<String, VideoKey>()
        private val workLapseKeys = HashMap<String, VideoKey>()
        private val clearedPhotos = HashMap<String, String>()
        private val clearedTimelapses = HashMap<String, String>()
        private val clearedWorkLapses = HashMap<String, String>()
        private val photoThumbnails = HashMap<String, String>()
        private val photoFiles = HashMap<String, String>()
        private val avatarFiles = HashMap<String, AvatarKey>()
        private val timelapseVideos = HashMap<String, String>()
        private val workLapseVideos = HashMap<String, String>()

        fun result() = MediaSyncResult(uploaded, downloaded, deleted, failed, tooLarge, stoppedAtLimit)

        suspend fun go() {
            val remote = backend.list(SyncPaths.MEDIA).associateByTo(HashMap()) { it.name }
            try {
                val state = ctx.store.current
                deleteRemovedRecords(state, remote)
                if (photoStorage.isSupported) {
                    uploadPhotoThumbnails(state, remote)
                    downloadPhotoThumbnails(state, remote)
                    uploadPhotos(state, remote)
                    uploadAvatars(state, remote)
                    downloadPhotos(state, remote)
                    downloadAvatars(state, remote)
                    uploadTimelapses(state, remote)
                    if (downloadTimelapseVideos) downloadTimelapses(state, remote)
                }
                if (workLapseStorage.isSupported) {
                    uploadWorkLapses(state, remote)
                    downloadWorkLapses(state, remote)
                }
            } finally {
                applyChanges()
            }
            if (ctx.allDevicesRead) deleteOrphans(remote)
        }

        // ---- Delete -------------------------------------------------------------------------

        private suspend fun deleteRemovedRecords(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            val photos = state.photos.filter { it.deleted && it.remoteKey != null }
            val lapses = state.timelapses.filter { it.deleted && it.remoteKey != null }
            val workLapses = state.workTimelapses.filter { it.deleted && it.remoteKey != null }
            var done = 0
            for (photo in photos) {
                if (done >= limits.maxDeletesPerRun) return
                val key = photo.remoteKey ?: continue
                val names = listOfNotNull(MediaKeys.nameOf(key), MediaKeys.photoThumbnailName(photo.id))
                if (deleteRemote(names, remote)) clearedPhotos[photo.id] = key
                done++
            }
            for (lapse in lapses) {
                if (done >= limits.maxDeletesPerRun) return
                val key = lapse.remoteKey ?: continue
                if (deleteRemote(listOfNotNull(MediaKeys.nameOf(key)), remote)) clearedTimelapses[lapse.id] = key
                done++
            }
            for (lapse in workLapses) {
                if (done >= limits.maxDeletesPerRun) return
                val key = lapse.remoteKey ?: continue
                if (deleteRemote(listOfNotNull(MediaKeys.nameOf(key)), remote)) clearedWorkLapses[lapse.id] = key
                done++
            }
        }

        /** Deletes [names] (missing ones are fine); `true` if all are gone. */
        private suspend fun deleteRemote(names: List<String>, remote: MutableMap<String, RemoteEntry>): Boolean {
            currentCoroutineContext().ensureActive()
            var ok = true
            for (name in names) {
                if (name !in remote) continue
                val gone = attempt { backend.delete(MediaKeys.of(name)) } != null
                if (gone) {
                    remote.remove(name)
                    deleted++
                } else {
                    ok = false
                }
            }
            return ok
        }

        private suspend fun deleteOrphans(remote: MutableMap<String, RemoteEntry>) {
            val state = ctx.store.current
            val referenced = HashSet<String>()
            state.photos.forEach { photo ->
                MediaKeys.nameOf(photo.remoteKey)?.let {
                    referenced += it
                    referenced += MediaKeys.photoThumbnailName(photo.id)
                }
            }
            state.accounts.forEach { account -> MediaKeys.nameOf(account.avatar?.remoteKey)?.let(referenced::add) }
            state.timelapses.forEach { lapse -> MediaKeys.nameOf(lapse.remoteKey)?.let(referenced::add) }
            state.workTimelapses.forEach { lapse -> MediaKeys.nameOf(lapse.remoteKey)?.let(referenced::add) }

            val now = ctx.clock.nowMillis()
            val token = ctx.link.token
            val log = readOrphanLog()?.takeIf { it.link == token }?.firstSeen.orEmpty()
            val orphans = remote.keys.filter { PhotoFileNames.isSafe(it) && it !in referenced }.sorted()
            val seen = HashMap<String, Long>()
            var done = 0
            for (name in orphans) {
                val since = log[name] ?: now
                if (now - since >= limits.orphanAgeMillis && done < limits.maxDeletesPerRun) {
                    done++
                    if (deleteRemote(listOf(name), remote)) continue
                }
                seen[name] = since
            }
            writeOrphanLog(OrphanLog(token, seen))
        }

        // ---- Upload -------------------------------------------------------------------------

        private suspend fun uploadPhotoThumbnails(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            val todo = state.photos.filter { photo ->
                val thumb = MediaKeys.photoThumbnailName(photo.id)
                !photo.deleted && photo.thumbnailFile != null && PhotoFileNames.isSafe(thumb) && thumb !in remote
            }
            todo.forEachIndexed { i, photo ->
                if (!canStart()) return
                ctx.reportProgress("Uploading previews ${i + 1}/${todo.size}")
                upload(MediaKeys.photoThumbnailName(photo.id), remote) { photoStorage.read(photo.thumbnailFile ?: return@upload null) }
            }
        }

        private suspend fun uploadPhotos(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            val live = state.photos.filter { !it.deleted && it.localFile != null && PhotoFileNames.isSafe(MediaKeys.photoName(it.id)) }
            val todo = live.filter { MediaKeys.photoName(it.id) !in remote }
            todo.forEachIndexed { i, photo ->
                if (!canStart()) return@forEachIndexed
                ctx.reportProgress("Uploading photos ${i + 1}/${todo.size}")
                upload(MediaKeys.photoName(photo.id), remote) { photoStorage.read(photo.localFile ?: return@upload null) }
            }
            // The key goes on once the full image is there (and the preview, if this device has one).
            live.forEach { photo ->
                val key = MediaKeys.of(MediaKeys.photoName(photo.id))
                val thumbThere = photo.thumbnailFile == null || MediaKeys.photoThumbnailName(photo.id) in remote
                if (photo.remoteKey != key && MediaKeys.photoName(photo.id) in remote && thumbThere) photoKeys[photo.id] = photo.updatedAt
            }
        }

        private suspend fun uploadAvatars(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            val live = state.accounts.mapNotNull { account ->
                val avatar = account.avatar ?: return@mapNotNull null
                val file = avatar.localFile ?: return@mapNotNull null
                if (account.isSample() || SampleData.bundledAvatarPath(avatar) != null || !PhotoFileNames.isSafe(file)) null
                else Triple(account.id, avatar, file)
            }
            val todo = live.filter { (_, _, file) -> file !in remote }
            todo.forEachIndexed { i, (_, _, file) ->
                if (!canStart()) return@forEachIndexed
                ctx.reportProgress("Uploading profile pictures ${i + 1}/${todo.size}")
                upload(file, remote) { photoStorage.read(file) }
            }
            live.forEach { (accountId, avatar, file) ->
                val key = MediaKeys.of(file)
                if (avatar.remoteKey != key && file in remote) avatarKeys[accountId] = AvatarKey(avatar.id, avatar.updatedAt, key)
            }
        }

        private suspend fun uploadTimelapses(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            // The video's content changes with its frames under the same name, so one without a key goes up again.
            val todo = state.timelapses.filter { lapse ->
                val name = TimelapseRepository.videoFileName(lapse.id)
                !lapse.deleted && lapse.videoFile != null && PhotoFileNames.isSafe(name) && (lapse.remoteKey == null || name !in remote)
            }
            todo.forEachIndexed { i, lapse ->
                if (!canStart()) return
                ctx.reportProgress("Uploading videos ${i + 1}/${todo.size}")
                val name = TimelapseRepository.videoFileName(lapse.id)
                if (upload(name, remote) { photoStorage.read(lapse.videoFile ?: return@upload null) }) {
                    timelapseKeys[lapse.id] = VideoKey(lapse.updatedAt, MediaKeys.of(name), lapse.videoFormat)
                }
            }
        }

        private suspend fun uploadWorkLapses(state: LocalState, remote: MutableMap<String, RemoteEntry>) {
            val live = state.workTimelapses.filter { lapse ->
                !lapse.deleted && lapse.finished && lapse.videoFile != null && PhotoFileNames.isSafe(WorkLapseRepository.videoFileName(lapse.id))
            }
            val todo = live.filter { WorkLapseRepository.videoFileName(it.id) !in remote }
            todo.forEachIndexed { i, lapse ->
                if (!canStart()) return@forEachIndexed
                ctx.reportProgress("Uploading work recordings ${i + 1}/${todo.size}")
                upload(WorkLapseRepository.videoFileName(lapse.id), remote) { workLapseStorage.readVideo(lapse.id) }
            }
            live.forEach { lapse ->
                val name = WorkLapseRepository.videoFileName(lapse.id)
                if (lapse.remoteKey != MediaKeys.of(name) && name in remote) {
                    workLapseKeys[lapse.id] = VideoKey(lapse.updatedAt, MediaKeys.of(name), lapse.videoFormat)
                }
            }
        }

        /** Reads the local file with [read] and writes it as `media/<name>`. `true` if it is there now. */
        private suspend fun upload(name: String, remote: MutableMap<String, RemoteEntry>, read: suspend () -> ByteArray?): Boolean {
            if (name in tooLargeNames) {
                tooLarge++
                return false
            }
            val data = attempt { read() } ?: return false
            if (data.size > limits.maxFileBytes) {
                tooLargeNames += name
                tooLarge++
                return false
            }
            val entry = attempt { backend.write(MediaKeys.of(name), data) } ?: return false
            remote[name] = entry
            count(data.size.toLong())
            uploaded++
            return true
        }

        // ---- Download -----------------------------------------------------------------------

        private suspend fun downloadPhotoThumbnails(state: LocalState, remote: Map<String, RemoteEntry>) {
            val todo = state.photos.filter { photo ->
                !photo.deleted && photo.remoteKey != null && photo.thumbnailFile == null &&
                    MediaKeys.photoThumbnailName(photo.id).let { PhotoFileNames.isSafe(it) && it in remote }
            }
            todo.forEachIndexed { i, photo ->
                if (!canStart()) return
                ctx.reportProgress("Downloading previews ${i + 1}/${todo.size}")
                val name = MediaKeys.photoThumbnailName(photo.id)
                if (download(name, remote)) photoThumbnails[photo.id] = name
            }
        }

        private suspend fun downloadPhotos(state: LocalState, remote: Map<String, RemoteEntry>) {
            val todo = state.photos.filter { photo ->
                !photo.deleted && photo.localFile == null && MediaKeys.nameOf(photo.remoteKey)?.let { it in remote } == true
            }
            todo.forEachIndexed { i, photo ->
                if (!canStart()) return
                ctx.reportProgress("Downloading photos ${i + 1}/${todo.size}")
                val name = MediaKeys.nameOf(photo.remoteKey) ?: return@forEachIndexed
                if (download(name, remote)) photoFiles[photo.id] = name
            }
        }

        private suspend fun downloadAvatars(state: LocalState, remote: Map<String, RemoteEntry>) {
            val todo = state.accounts.filter { account ->
                val avatar = account.avatar
                !account.isSample() && avatar != null && avatar.localFile == null && SampleData.bundledAvatarPath(avatar) == null &&
                    MediaKeys.nameOf(avatar.remoteKey)?.let { it in remote } == true
            }
            todo.forEachIndexed { i, account ->
                if (!canStart()) return
                ctx.reportProgress("Downloading profile pictures ${i + 1}/${todo.size}")
                val avatar = account.avatar ?: return@forEachIndexed
                val key = avatar.remoteKey ?: return@forEachIndexed
                val name = MediaKeys.nameOf(key) ?: return@forEachIndexed
                if (download(name, remote)) avatarFiles[account.id] = AvatarKey(avatar.id, avatar.updatedAt, key)
            }
        }

        private suspend fun downloadTimelapses(state: LocalState, remote: Map<String, RemoteEntry>) {
            val todo = state.timelapses.filter { lapse ->
                !lapse.deleted && lapse.videoFile == null && lapse.remoteKey == MediaKeys.of(TimelapseRepository.videoFileName(lapse.id)) &&
                    MediaKeys.nameOf(lapse.remoteKey)?.let { it in remote } == true
            }
            todo.forEachIndexed { i, lapse ->
                if (!canStart()) return
                ctx.reportProgress("Downloading videos ${i + 1}/${todo.size}")
                val key = lapse.remoteKey ?: return@forEachIndexed
                val name = MediaKeys.nameOf(key) ?: return@forEachIndexed
                if (download(name, remote)) timelapseVideos[lapse.id] = key
            }
        }

        private suspend fun downloadWorkLapses(state: LocalState, remote: Map<String, RemoteEntry>) {
            val todo = state.workTimelapses.filter { lapse ->
                !lapse.deleted && lapse.finished && lapse.videoFile == null &&
                    lapse.remoteKey == MediaKeys.of(WorkLapseRepository.videoFileName(lapse.id)) &&
                    MediaKeys.nameOf(lapse.remoteKey)?.let { it in remote } == true
            }
            todo.forEachIndexed { i, lapse ->
                if (!canStart()) return
                ctx.reportProgress("Downloading work recordings ${i + 1}/${todo.size}")
                val key = lapse.remoteKey ?: return@forEachIndexed
                val name = MediaKeys.nameOf(key) ?: return@forEachIndexed
                if (download(name, remote, workLapseId = lapse.id)) workLapseVideos[lapse.id] = key
            }
        }

        /**
         * Reads `media/<name>` and keeps it in the photo folder, or as the video of the work timelapse
         * [workLapseId]. `true` if it is here now.
         */
        private suspend fun download(name: String, remote: Map<String, RemoteEntry>, workLapseId: String? = null): Boolean {
            val entry = remote[name] ?: return false
            if (entry.size > limits.maxFileBytes) {
                tooLarge++
                return false
            }
            // Already here, e.g. the store update after an earlier download didn't happen.
            if (workLapseId == null && attempt { photoStorage.exists(name) } == true) return true
            val data = attempt { backend.read(MediaKeys.of(name)) } ?: return false
            if (data.size > limits.maxFileBytes) {
                tooLarge++
                return false
            }
            count(data.size.toLong())
            val written = attempt {
                if (workLapseId == null) photoStorage.write(name, data) else workLapseStorage.writeVideo(workLapseId, data)
            } ?: return false
            if (!written) {
                failed++
                return false
            }
            downloaded++
            return true
        }

        // ---- Store --------------------------------------------------------------------------

        /** Writes keys, cleared keys and downloaded file names into the store in one update. */
        private fun applyChanges() {
            val nothing = photoKeys.isEmpty() && avatarKeys.isEmpty() && timelapseKeys.isEmpty() && workLapseKeys.isEmpty() &&
                clearedPhotos.isEmpty() && clearedTimelapses.isEmpty() && clearedWorkLapses.isEmpty() &&
                photoThumbnails.isEmpty() && photoFiles.isEmpty() && avatarFiles.isEmpty() &&
                timelapseVideos.isEmpty() && workLapseVideos.isEmpty()
            if (nothing) return
            val now = ctx.clock.nowMillis()
            fun bump(updatedAt: Long) = maxOf(now, updatedAt + 1)
            ctx.store.update { state ->
                state.copy(
                    photos = state.photos.map { photo ->
                        var p = photo
                        // Only if the record didn't change meanwhile; otherwise the next run looks again.
                        photoKeys[p.id]?.let { seen ->
                            if (!p.deleted && p.updatedAt == seen) p = p.copy(remoteKey = MediaKeys.of(MediaKeys.photoName(p.id)), updatedAt = bump(p.updatedAt))
                        }
                        clearedPhotos[p.id]?.let { key ->
                            if (p.deleted && p.remoteKey == key) p = p.copy(remoteKey = null, updatedAt = bump(p.updatedAt))
                        }
                        // Device-local file names: no updatedAt bump.
                        photoThumbnails[p.id]?.let { if (!p.deleted && p.thumbnailFile == null) p = p.copy(thumbnailFile = it) }
                        photoFiles[p.id]?.let { if (!p.deleted && p.localFile == null) p = p.copy(localFile = it) }
                        p
                    },
                    accounts = state.accounts.map { account ->
                        var a = account
                        avatarKeys[a.id]?.let { k ->
                            val avatar = a.avatar
                            if (avatar != null && avatar.id == k.avatarId && avatar.updatedAt == k.updatedAt) {
                                val stamp = bump(maxOf(avatar.updatedAt, a.updatedAt))
                                a = a.copy(avatar = avatar.copy(remoteKey = k.key, updatedAt = stamp), updatedAt = stamp)
                            }
                        }
                        avatarFiles[a.id]?.let { k ->
                            val avatar = a.avatar
                            if (avatar != null && avatar.id == k.avatarId && avatar.remoteKey == k.key && avatar.localFile == null) {
                                a = a.copy(avatar = avatar.copy(localFile = MediaKeys.nameOf(k.key)))
                            }
                        }
                        a
                    },
                    timelapses = state.timelapses.map { lapse ->
                        var t = lapse
                        timelapseKeys[t.id]?.let { k ->
                            if (!t.deleted && t.updatedAt == k.updatedAt) {
                                t = t.copy(remoteKey = k.key, remoteVideoFormat = k.format, updatedAt = bump(t.updatedAt))
                            }
                        }
                        clearedTimelapses[t.id]?.let { key ->
                            if (t.deleted && t.remoteKey == key) t = t.copy(remoteKey = null, remoteVideoFormat = null, updatedAt = bump(t.updatedAt))
                        }
                        timelapseVideos[t.id]?.let { key ->
                            if (!t.deleted && t.remoteKey == key && t.videoFile == null) {
                                t = t.copy(videoFile = TimelapseRepository.videoFileName(t.id), videoFormat = t.remoteVideoFormat)
                            }
                        }
                        t
                    },
                    workTimelapses = state.workTimelapses.map { lapse ->
                        var w = lapse
                        workLapseKeys[w.id]?.let { k ->
                            if (!w.deleted && w.updatedAt == k.updatedAt) {
                                w = w.copy(remoteKey = k.key, remoteVideoFormat = k.format, updatedAt = bump(w.updatedAt))
                            }
                        }
                        clearedWorkLapses[w.id]?.let { key ->
                            if (w.deleted && w.remoteKey == key) w = w.copy(remoteKey = null, remoteVideoFormat = null, updatedAt = bump(w.updatedAt))
                        }
                        workLapseVideos[w.id]?.let { key ->
                            if (!w.deleted && w.remoteKey == key && w.videoFile == null) {
                                w = w.copy(videoFile = WorkLapseRepository.videoFileName(w.id), videoFormat = w.remoteVideoFormat)
                            }
                        }
                        w
                    },
                )
            }
        }

        // ---- Helpers ------------------------------------------------------------------------

        /** Whether another file may start in this run; stops early when the sync is cancelled. */
        private suspend fun canStart(): Boolean {
            currentCoroutineContext().ensureActive()
            val ok = files < limits.maxRunFiles && bytes < limits.maxRunBytes &&
                started.elapsedNow().inWholeMilliseconds < limits.maxRunMillis
            if (!ok) stoppedAtLimit = true
            return ok
        }

        private fun count(size: Long) {
            files++
            bytes += size
        }

        /**
         * Runs [block]; a single failure is counted and gives `null`. A lost connection, permission,
         * login or folder stops the whole run, since nothing else would work either.
         */
        private suspend fun <T> attempt(block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SyncException) {
            if (e !is SyncException.Other) throw e
            failed++
            null
        } catch (e: Exception) {
            failed++
            null
        }
    }

    private fun readOrphanLog(): OrphanLog? = settings.getStringOrNull(KEY_ORPHANS)?.let {
        runCatching { AppJson.decodeFromString<OrphanLog>(it) }.getOrNull()
    }

    private fun writeOrphanLog(log: OrphanLog) {
        if (log.firstSeen.isEmpty()) settings.remove(KEY_ORPHANS) else settings.putString(KEY_ORPHANS, AppJson.encodeToString(log))
    }

    private class AvatarKey(val avatarId: String, val updatedAt: Long, val key: String)

    private class VideoKey(val updatedAt: Long, val key: String, val format: String?)

    /** When each unreferenced file in [link]'s `media/` folder was first seen (device-local, in Settings). */
    @Serializable
    private data class OrphanLog(val link: String, val firstSeen: Map<String, Long>)

    companion object {
        const val KEY_ORPHANS = "sync_media_orphans"
    }
}

private fun LocalAccount.isSample() = id.startsWith("sample-")
