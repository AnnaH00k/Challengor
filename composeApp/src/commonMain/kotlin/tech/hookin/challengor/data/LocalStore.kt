package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.datetime.LocalDate

/**
 * Holds the [LocalState] in memory, exposes it as a flow and persists every change.
 *
 * On first start (no stored state yet), data from the previous app version is migrated once.
 * If stored state exists but cannot be decoded, the raw text is kept under a backup key
 * before starting fresh, so a bad load never silently destroys the user's data.
 */
class LocalStore(
    private val settings: Settings,
    migration: LegacyMigration,
    nowMillis: () -> Long = { 0L },
    private val today: () -> LocalDate = SystemClock::today,
) {
    private val store = JsonSettingsStore(settings)

    private val _state = MutableStateFlow(initialState(migration, nowMillis))
    val state: StateFlow<LocalState> = _state.asStateFlow()

    val current: LocalState get() = _state.value

    fun update(transform: (LocalState) -> LocalState) {
        val updated = _state.updateAndGet(transform)
        store.save(KEY_STATE, updated)
    }

    private fun initialState(migration: LegacyMigration, nowMillis: () -> Long): LocalState {
        val raw = settings.getStringOrNull(KEY_STATE)
            ?: return migrate(migration.migrate(store), today(), nowMillis()).also { store.save(KEY_STATE, it) }
        val decoded = runCatching { AppJson.decodeFromString<LocalState>(raw) }.getOrNull()
        if (decoded != null) {
            return migrate(decoded, today(), nowMillis()).also { if (it != decoded) store.save(KEY_STATE, it) }
        }
        settings.putString("$KEY_CORRUPT_PREFIX${nowMillis()}", raw)
        return LocalState(schemaVersion = LocalState.SCHEMA_VERSION).also { store.save(KEY_STATE, it) }
    }

    internal companion object {
        /**
         * Upgrades state written by an older schema version, on [today].
         * - 3: freezes are only earned by ads from [today] on; missed days before it keep the weekly freeze.
         * - 4: no-op; task recurrence, open-ended timing and personal challenges only add fields with defaults.
         * - 5: no-op; calendar events are a new list that starts empty.
         * - 6: time entries and timers get their user; the personal "Everyday" challenge is removed and
         *   its time kept as entries without a challenge (see [withoutPersonalChallenges]), at [now].
         */
        fun migrate(state: LocalState, today: LocalDate, now: Long = 0L): LocalState {
            if (state.schemaVersion >= LocalState.SCHEMA_VERSION) return state
            var upgraded = state
            if (upgraded.schemaVersion < 3) upgraded = upgraded.copy(adFreezesSince = upgraded.adFreezesSince ?: today)
            // 4 and 5: nothing to convert, the stored data only gains fields with defaults.
            if (upgraded.schemaVersion < 6) upgraded = upgraded.withTimeOwners().withoutPersonalChallenges(now)
            return upgraded.copy(schemaVersion = LocalState.SCHEMA_VERSION)
        }

        const val KEY_STATE = "state_v2"
        const val KEY_CORRUPT_PREFIX = "state_v2_corrupt_"
    }
}
