package tech.hookin.challengor.data

import com.russhwolf.settings.Settings

/**
 * Builds the app's long-lived objects once. Hand-written instead of a DI library.
 * [seedSamples] adds the built-in [SampleData] challenges on start; tests turn it off.
 */
class AppContainer(
    settings: Settings = provideSettings(),
    val clock: AppClock = SystemClock,
    passwordHasher: PasswordHasher = PasswordHasher(),
    seedSamples: Boolean = true,
) {
    val store = LocalStore(settings, LegacyMigration(passwordHasher, clock, AuthRepository::roleFor))
    val auth = AuthRepository(store, passwordHasher, clock)
    val challenges = ChallengeRepository(store, clock)
    val preferences = AppPreferences(settings)
    val transfer = TransferRepository(store, preferences, clock)

    init {
        if (seedSamples) seedSamples()
    }

    /** Adds missing sample challenges. Saves only if something was added. */
    private fun seedSamples() {
        val seeded = SampleData.seed(store.current, clock.today(), clock.nowMillis())
        if (seeded !== store.current) store.update { seeded }
    }

    /** Wipes everything stored on this device and starts fresh, with the sample challenges again. */
    fun deleteAllData() {
        store.update { SampleData.seed(LocalState(), clock.today(), clock.nowMillis()) }
    }
}
