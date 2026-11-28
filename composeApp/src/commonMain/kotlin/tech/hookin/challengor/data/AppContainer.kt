package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Builds the app's long-lived objects once. Hand-written instead of a DI library.
 * [seedSamples] adds the built-in [SampleData] challenges on start; tests turn it off.
 */
class AppContainer(
    settings: Settings = provideSettings(),
    val clock: AppClock = SystemClock,
    passwordHasher: PasswordHasher = PasswordHasher(),
    photoStorage: PhotoStorage = providePhotoStorage(),
    seedSamples: Boolean = true,
) {
    val store = LocalStore(settings, LegacyMigration(passwordHasher, clock, AuthRepository::roleFor))
    val auth = AuthRepository(store, passwordHasher, clock)
    val challenges = ChallengeRepository(store, clock)
    val preferences = AppPreferences(settings)
    val transfer = TransferRepository(store, preferences, clock)
    val diary = DiaryRepository(store, photoStorage, clock)
    val profilePictures = ProfilePictureRepository(store, photoStorage, clock)

    /** For file work that outlives a screen, e.g. removing photo files after "delete all data". */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        if (seedSamples) seedSamples()
        // Photo files can be missing after a backup restore (app or Android backup); don't show them as empty.
        backgroundScope.launch { forgetMissingFiles() }
    }

    private suspend fun forgetMissingFiles() {
        diary.forgetMissingFiles()
        profilePictures.forgetMissingFiles()
    }

    /** Restores a backup file; see [TransferRepository.importBackup]. Photo files aren't part of backups yet. */
    fun importBackup(text: String): Boolean =
        transfer.importBackup(text).also { ok -> if (ok) backgroundScope.launch { forgetMissingFiles() } }

    /** Adds missing sample challenges. Saves only if something was added. */
    private fun seedSamples() {
        val seeded = SampleData.seed(store.current, clock.today(), clock.nowMillis())
        if (seeded !== store.current) store.update { seeded }
    }

    /** Wipes everything stored on this device (photo files included) and starts fresh, with the sample challenges again. */
    fun deleteAllData() {
        val before = store.current
        store.update { SampleData.seed(LocalState(), clock.today(), clock.nowMillis()) }
        backgroundScope.launch {
            diary.deleteFiles(before.photos)
            profilePictures.deleteFiles(before.accounts)
        }
    }
}
