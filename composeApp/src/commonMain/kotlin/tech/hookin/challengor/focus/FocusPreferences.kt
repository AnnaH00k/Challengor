package tech.hookin.challengor.focus

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What focus mode does besides the clock; remembered for the next focus. */
class FocusPreferences(private val settings: Settings) {
    private val _silence = MutableStateFlow(settings.getBoolean(KEY_SILENCE, true))

    /** Turn on Do Not Disturb while focusing (where the platform allows it). On by default. */
    val silence: StateFlow<Boolean> = _silence.asStateFlow()

    fun setSilence(on: Boolean) {
        settings.putBoolean(KEY_SILENCE, on)
        _silence.value = on
    }

    private val _pin = MutableStateFlow(settings.getBoolean(KEY_PIN, false))

    /** Pin the screen while focusing. Off by default: the system asks to confirm each time. */
    val pin: StateFlow<Boolean> = _pin.asStateFlow()

    fun setPin(on: Boolean) {
        settings.putBoolean(KEY_PIN, on)
        _pin.value = on
    }

    private companion object {
        const val KEY_SILENCE = "focus_silence"
        const val KEY_PIN = "focus_pin"
    }
}
