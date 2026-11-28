package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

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
            ?: return migrate(migration.migrate(store)).also { store.save(KEY_STATE, it) }
        val decoded = runCatching { AppJson.decodeFromString<LocalState>(raw) }.getOrNull()
        if (decoded != null) {
            return migrate(decoded).also { if (it != decoded) store.save(KEY_STATE, it) }
        }
        settings.putString("$KEY_CORRUPT_PREFIX${nowMillis()}", raw)
        return LocalState().also { store.save(KEY_STATE, it) }
    }

    /** Upgrades state written by an older schema version. */
    private fun migrate(state: LocalState): LocalState =
        if (state.schemaVersion >= LocalState.SCHEMA_VERSION) state
        else state.copy(schemaVersion = LocalState.SCHEMA_VERSION)

    internal companion object {
        const val KEY_STATE = "state_v2"
        const val KEY_CORRUPT_PREFIX = "state_v2_corrupt_"
    }
}
