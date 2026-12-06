package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.concurrent.Volatile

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

    private val _corruptCopies = MutableStateFlow(readCorruptCopies())

    /** Keys of the kept copies of stored data that couldn't be read, oldest first. */
    val corruptCopies: StateFlow<List<String>> = _corruptCopies.asStateFlow()

    private val _corruptionNotice = MutableStateFlow(hasUnseenCorruptCopy())

    /**
     * True while the user hasn't been told about the newest kept copy: the app then explains once that
     * the data couldn't be read and a copy was kept. Answered with [deleteCorruptCopies] or [dismissCorruptionNotice].
     */
    val corruptionNotice: StateFlow<Boolean> = _corruptionNotice.asStateFlow()

    /** "Not now": the copies stay, and the notice comes back only if another copy is kept. */
    fun dismissCorruptionNotice() {
        _corruptCopies.value.lastOrNull()?.let { settings.putString(KEY_CORRUPT_SEEN, it) }
        _corruptionNotice.value = false
    }

    /** Deletes the kept copies. Only on the user's explicit request: they are the last trace of the old data. */
    fun deleteCorruptCopies() {
        _corruptCopies.value.forEach(settings::remove)
        settings.remove(KEY_CORRUPT_SEEN)
        _corruptCopies.value = emptyList()
        _corruptionNotice.value = false
    }

    private fun readCorruptCopies(): List<String> =
        settings.keys.filter { it.startsWith(KEY_CORRUPT_PREFIX) }
            .sortedBy { it.removePrefix(KEY_CORRUPT_PREFIX).toLongOrNull() ?: 0L }

    private fun hasUnseenCorruptCopy(): Boolean {
        val newest = _corruptCopies.value.lastOrNull() ?: return false
        return settings.getStringOrNull(KEY_CORRUPT_SEEN) != newest
    }

    /** Wakes the background writer; conflated, so a burst of changes is written once. */
    private val pendingSave = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var savesInBackground = false

    fun update(transform: (LocalState) -> LocalState) {
        val updated = _state.updateAndGet(transform)
        if (savesInBackground) pendingSave.trySend(Unit) else store.save(KEY_STATE, updated)
    }

    /**
     * From now on, writes changes on [scope] instead of in [update]: encoding the whole state takes
     * long enough to freeze the screen (e.g. after ticking off a task). One writer always stores the
     * newest state, so writes can't land out of order. Call once, from the running app; tests keep
     * the synchronous writes so a second store on the same settings sees every change.
     */
    fun saveInBackground(scope: CoroutineScope) {
        savesInBackground = true
        scope.launch {
            for (signal in pendingSave) store.save(KEY_STATE, _state.value)
        }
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
         * - 7: challenges imported from Clockify become tracking-only (see [withTrackingOnlyClockify]).
         * - 8: in projects an entry's description is its task (see [withDescriptionsAsTasks]), at [now].
         * - 9: no-op; billing only adds fields with defaults.
         * - 10: no-op; account `updatedAt` and `timerUpdatedAt` are new fields with defaults (0 / empty).
         * - 11: no-op; account `mergedInto` is a new field that defaults to `null`.
         */
        fun migrate(state: LocalState, today: LocalDate, now: Long = 0L): LocalState {
            if (state.schemaVersion >= LocalState.SCHEMA_VERSION) return state
            var upgraded = state
            if (upgraded.schemaVersion < 3) upgraded = upgraded.copy(adFreezesSince = upgraded.adFreezesSince ?: today)
            // 4 and 5: nothing to convert, the stored data only gains fields with defaults.
            if (upgraded.schemaVersion < 6) upgraded = upgraded.withTimeOwners().withoutPersonalChallenges(now)
            if (upgraded.schemaVersion < 7) upgraded = upgraded.withTrackingOnlyClockify(today)
            if (upgraded.schemaVersion < 8) upgraded = upgraded.withDescriptionsAsTasks(now)
            // 9: billing only adds fields with defaults.
            // 10: account updatedAt and timerUpdatedAt start at 0 / empty; nothing to convert.
            // 11: account mergedInto starts as null; nothing to convert.
            return upgraded.copy(schemaVersion = LocalState.SCHEMA_VERSION)
        }

        const val KEY_STATE = "state_v2"
        const val KEY_CORRUPT_PREFIX = "state_v2_corrupt_"

        /** The newest kept copy the user was told about (see [corruptionNotice]); not itself a copy. */
        const val KEY_CORRUPT_SEEN = "corrupt_copy_seen"
    }
}
