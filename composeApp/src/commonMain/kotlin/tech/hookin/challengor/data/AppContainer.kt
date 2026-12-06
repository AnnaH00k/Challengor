package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tech.hookin.challengor.focus.FocusPreferences
import tech.hookin.challengor.data.billing.BillingClient
import tech.hookin.challengor.data.billing.NoBilling
import tech.hookin.challengor.data.billing.provideBillingClient
import tech.hookin.challengor.data.sync.ProfileMergeRepository
import tech.hookin.challengor.data.sync.MediaSync
import tech.hookin.challengor.data.sync.SyncEngine
import tech.hookin.challengor.data.sync.SyncExtension
import tech.hookin.challengor.data.sync.SyncProvider
import tech.hookin.challengor.data.sync.provideSyncProviders
import tech.hookin.challengor.notifications.NoNotifications
import tech.hookin.challengor.notifications.NotificationCenter
import tech.hookin.challengor.notifications.NotificationScheduler
import tech.hookin.challengor.notifications.provideNotificationScheduler
import tech.hookin.challengor.ui.components.syncAdFree
import tech.hookin.challengor.worklapse.WorkLapseCapture
import tech.hookin.challengor.worklapse.WorkLapseRecorder
import tech.hookin.challengor.worklapse.provideWorkLapseRecorder
import kotlin.concurrent.Volatile
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.measureTime

/**
 * Builds the app's long-lived objects once. Hand-written instead of a DI library.
 * [seedSamples] adds the built-in [SampleData] challenges on start; tests turn it off.
 * [syncProviders] and [syncExtensions] plug storages and extras into [sync]; tests pass fakes. By default
 * [MediaSync] is the one extension ("Text + photos & videos").
 */
class AppContainer(
    private val settings: Settings = provideSettings(),
    val clock: AppClock = SystemClock,
    passwordHasher: PasswordHasher = PasswordHasher(),
    photoStorage: PhotoStorage = providePhotoStorage(),
    seedSamples: Boolean = true,
    notificationScheduler: NotificationScheduler = NoNotifications,
    videoEncoder: VideoEncoder = provideVideoEncoder(),
    billing: BillingClient = NoBilling(),
    workLapseStorage: WorkLapseStorage = provideWorkLapseStorage(),
    syncProviders: List<SyncProvider> = provideSyncProviders(),
    syncExtensions: List<SyncExtension> = listOf(
        MediaSync(settings, photoStorage, workLapseStorage, downloadTimelapseVideos = videoEncoder.isSupported),
    ),
) {
    val store = LocalStore(settings, LegacyMigration(passwordHasher, clock, AuthRepository::roleFor), clock::nowMillis, clock::today)
    val auth = AuthRepository(store, passwordHasher, clock)
    val challenges = ChallengeRepository(store, clock)
    val personalTasks = PersonalTaskRepository(store, clock)
    val calendar = CalendarRepository(store, clock)
    val gamification = GamificationRepository(store, clock)
    val preferences = AppPreferences(settings)
    val transfer = TransferRepository(store, preferences, clock)
    val clockify = ClockifyImporter(store, clock)
    val diary = DiaryRepository(store, photoStorage, clock)
    val profilePictures = ProfilePictureRepository(store, photoStorage, clock)
    val timelapses = TimelapseRepository(store, photoStorage, videoEncoder, clock) { mediaSyncOn }
    val notifications = NotificationCenter(store, preferences, challenges, clock, notificationScheduler)
    val focusPreferences = FocusPreferences(settings)
    val entitlements = EntitlementRepository(billing, preferences, clock)
    val workLapses = WorkLapseRepository(store, workLapseStorage, videoEncoder, clock)
    val workLapseCapture = WorkLapseCapture(workLapses, workLapseStorage, clock)

    /** Syncs the data with the user's other devices through a folder or cloud storage they pick. */
    val sync = SyncEngine(store, settings, preferences, clock, syncProviders, syncExtensions)

    /** "Is <name> you?": offers to merge this device's profile with another device's one. */
    val profileMerge = ProfileMergeRepository(store, settings, sync, clock)

    /** "Text + photos & videos" is on and connected: files missing here may still come from other devices. */
    private val mediaSyncOn: Boolean get() = sync.link.value != null && sync.mediaEnabled.value && sync.hasMediaSync

    /** Films work timelapses; created on first use, since it may touch the camera APIs. */
    val workLapseRecorder: WorkLapseRecorder by lazy { provideWorkLapseRecorder(workLapseCapture) }

    /** For file work that outlives a screen, e.g. removing photo files after "delete all data". */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** How long adding the samples took on start, for [StartupTiming]. */
    private var seedMillis = 0L

    init {
        if (seedSamples) seedMillis = TimeSource.Monotonic.measureTime { seedSamples() }.inWholeMilliseconds
        // Updated installs: someone who already has a profile skips the first-run intro.
        if (!preferences.tutorialSeen.value && auth.currentUser() != null) preferences.markTutorialSeen()
        // Photo files can be missing after a backup restore (app or Android backup); don't show them as empty.
        backgroundScope.launch { forgetMissingFiles() }
        // A deleted photo must not live on inside an exported timelapse video.
        backgroundScope.launch {
            store.state.map { s -> s.photos.count { it.deleted } }.distinctUntilChanged().drop(1)
                .collect { timelapses.cleanUpVideos() }
        }
    }

    /** Best effort: storage that can't be read (e.g. FileKit not set up in JVM tests) must not crash the app. */
    private suspend fun forgetMissingFiles() {
        runCatching {
            diary.forgetMissingFiles()
            profilePictures.forgetMissingFiles()
            timelapses.cleanUpVideos()
            workLapses.cleanUp()
        }
    }

    /**
     * Restores a backup file; see [TransferRepository.importBackup]. Photo files aren't part of backups yet.
     * With sync on, this is "Restore and sync": the next sync merges the other devices' data in again,
     * and the newer change of each record wins.
     */
    fun importBackup(text: String): BackupImport =
        transfer.importBackup(text).also { result ->
            if (result !is BackupImport.Restored) return@also
            // A recording going on belonged to the data the backup replaced.
            if (workLapseCapture.state.value.active) workLapseRecorder.stop()
            backgroundScope.launch { forgetMissingFiles() }
            if (sync.link.value != null) sync.mergeAgain()
        }

    /**
     * "Disconnect and restore": stops syncing (and removes this device's file from the sync folder), then
     * restores the backup, so the other devices' data doesn't come back. Changes nothing if the backup
     * can't be used.
     */
    suspend fun disconnectSyncAndImportBackup(text: String): BackupImport {
        transfer.backupProblem(text)?.let { return it }
        sync.disconnect(deleteOwnFile = true)
        return importBackup(text)
    }

    /** Starts work that follows the data for the app's lifetime, like keeping notifications up to date. */
    private fun startBackgroundWork() {
        store.saveInBackground(backgroundScope)
        notifications.start(backgroundScope)
        // Purchases: the ad-free subscription switches all ads off (AdsConfig.adFree).
        backgroundScope.syncAdFree(entitlements.entitlements)
        entitlements.start(backgroundScope)
        sync.start(backgroundScope)
    }

    companion object {
        /** The store client of [shared]. [startLoading] creates it on the main thread. */
        private val sharedBilling: BillingClient by lazy { provideBillingClient() }

        /**
         * The one container of the running app. The UI, notification buttons and alarms must all share it:
         * two containers would each hold their own copy of the data and overwrite each other's changes.
         *
         * Building it reads, decodes and upgrades all stored data, which takes seconds once there is a year of it.
         * The app's launch therefore builds it in the background ([startLoading], [awaitShared]); reading this
         * waits until it is built.
         */
        val shared: AppContainer by lazy {
            val building = TimeSource.Monotonic.markNow()
            AppContainer(
                notificationScheduler = provideNotificationScheduler(),
                billing = sharedBilling,
            ).also {
                it.startBackgroundWork()
                loaded = it
                StartupTiming.containerReady(building.elapsedNow().inWholeMilliseconds, it.seedMillis)
            }
        }

        /** [shared] once it is built, else `null`. Never waits. */
        @Volatile
        var loaded: AppContainer? = null
            private set

        private val loading: Deferred<AppContainer> by lazy {
            CoroutineScope(Dispatchers.Default).async { shared }
        }

        /**
         * Starts building [shared] in the background. Call from the main thread at launch, before anything
         * waits for the container: on the main thread, a long load freezes the app (Android reports it as
         * not responding).
         */
        fun startLoading() {
            sharedBilling
            loading
        }

        /** [shared], built in the background if it isn't yet. */
        suspend fun awaitShared(): AppContainer = loaded ?: loading.await()
    }

    /**
     * Adds missing sample challenges. When nothing is missing or outdated, [SampleData.seed] returns the
     * same state object, so this costs a few lookups and neither copies nor saves anything.
     */
    private fun seedSamples() {
        val seeded = SampleData.seed(store.current, clock.today(), clock.nowMillis())
        if (seeded !== store.current) store.update { seeded }
    }

    /**
     * "Disconnect and delete on this device": stops syncing (and removes this device's file from the sync
     * folder), then [deleteAllData]. The other devices keep their data.
     */
    suspend fun disconnectSyncAndDeleteAllData() {
        sync.disconnect(deleteOwnFile = true)
        deleteAllData()
    }

    /**
     * "Delete everywhere" while sync is on: soft-deletes every synced record with the current time, so the
     * next sync deletes it on the other devices too (see [withAllDataDeletedEverywhere]). Samples and
     * profiles stay. A mass change only ever made because the user chose it.
     */
    fun deleteAllDataEverywhere() {
        val before = store.current
        if (workLapseCapture.state.value.active) workLapseRecorder.stop()
        store.update { it.withAllDataDeletedEverywhere(clock.nowMillis()) }
        val after = store.current
        val ids = (after.photos.filter { it.deleted }.map { it.id } + after.timelapses.filter { it.deleted }.map { it.id } +
            after.workTimelapses.filter { it.deleted }.map { it.id }).toHashSet()
        backgroundScope.launch {
            // Files of deleted records only; a kept sample record keeps its files.
            diary.deleteFiles(before.photos.filter { it.id in ids })
            timelapses.deleteFiles(before.timelapses.filter { it.id in ids })
            workLapses.deleteFiles(before.workTimelapses.filter { it.id in ids })
        }
        sync.onAppResumed()
    }

    /** Wipes everything stored on this device (photo files included) and starts fresh, with the sample challenges again. */
    fun deleteAllData() {
        val before = store.current
        // A recording going on would otherwise save frames for data that no longer exists.
        if (workLapseCapture.state.value.active) workLapseRecorder.stop()
        // A fresh start has no streak from before, so no weekly freezes either.
        store.update { SampleData.seed(LocalState(schemaVersion = LocalState.SCHEMA_VERSION), clock.today(), clock.nowMillis()) }
        backgroundScope.launch {
            diary.deleteFiles(before.photos)
            profilePictures.deleteFiles(before.accounts)
            timelapses.deleteFiles(before.timelapses)
            workLapses.deleteFiles(before.workTimelapses)
        }
    }
}

/**
 * Two log lines per launch, to see whether startup got slower: when the data is ready and when the first
 * frame with it is drawn. Silent unless the platform shell calls [begin] (desktop and Android debug builds);
 * times count from that call.
 */
object StartupTiming {
    @Volatile
    private var start: TimeMark? = null

    @Volatile
    private var log: ((String) -> Unit)? = null
    private var firstFrameLogged = false

    /** Call first thing at launch; [log] prints one line. */
    fun begin(log: (String) -> Unit) {
        start = TimeSource.Monotonic.markNow()
        this.log = log
    }

    internal fun containerReady(buildMillis: Long, seedMillis: Long) {
        val since = start ?: return
        log?.invoke("Startup: data ready after ${since.elapsedNow().inWholeMilliseconds} ms (loading $buildMillis ms, samples $seedMillis ms)")
    }

    /** The first frame showing the app's content was drawn. Logged once; call from the main thread. */
    fun firstFrame() {
        val since = start ?: return
        if (firstFrameLogged) return
        firstFrameLogged = true
        log?.invoke("Startup: first frame after ${since.elapsedNow().inWholeMilliseconds} ms")
    }
}
