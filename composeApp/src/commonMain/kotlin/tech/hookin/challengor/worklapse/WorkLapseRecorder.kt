package tech.hookin.challengor.worklapse

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.StateFlow
import tech.hookin.challengor.model.CameraFacing

/** What the work timelapse recorder is doing; read by the bubble, the notification and the screens. */
enum class RecorderStatus { IDLE, RECORDING, PAUSED }

/**
 * The recorder's state, published for the whole app.
 *
 * @property id The work timelapse being recorded, `null` when idle.
 * @property recordedMs Recorded time up to [resumedAt] (or up to the pause); see [elapsedMs].
 * @property resumedAt When recording last started or resumed, `null` while paused.
 * @property autoPaused Paused by the app itself because it left the screen (iOS); the user resumes.
 */
data class WorkLapseRecorderState(
    val status: RecorderStatus = RecorderStatus.IDLE,
    val id: String? = null,
    val camera: CameraFacing = CameraFacing.FRONT,
    val frameCount: Int = 0,
    val intervalMs: Long = 0,
    val recordedMs: Long = 0,
    val resumedAt: Long? = null,
    val autoPaused: Boolean = false,
) {
    val active: Boolean get() = status != RecorderStatus.IDLE

    /** Time recorded so far at [nowMillis], pauses not counted. */
    fun elapsedMs(nowMillis: Long): Long = recordedMs + (resumedAt?.let { (nowMillis - it).coerceAtLeast(0) } ?: 0)
}

/**
 * Films the user at work for a work timelapse: Android with a camera foreground service that keeps
 * going in the background, iOS while the app is open (it pauses itself when the app leaves the
 * screen). Elsewhere [isSupported] is `false` and the option is hidden.
 *
 * Recording only ends when the user taps Stop (bubble, notification or recorder screen).
 */
interface WorkLapseRecorder {
    val isSupported: Boolean
    val state: StateFlow<WorkLapseRecorderState>

    /** Starts filming the work timelapse [id] with [camera]. Call while the app is on screen. */
    fun start(id: String, camera: CameraFacing)
    fun pause()
    fun resume()

    /** Ends the recording and saves it as finished; returns its id, `null` if nothing was recorded. */
    fun stop(): String?
}

/** The platform recorder, driving the shared [capture]. */
expect fun provideWorkLapseRecorder(capture: WorkLapseCapture): WorkLapseRecorder

/**
 * The live camera picture of the running recording, for the bubble. Shows nothing where there is
 * no recorder or nothing is recorded.
 */
@Composable
expect fun WorkLapseCameraPreview(modifier: Modifier = Modifier)

/** Used where nothing can be recorded; it can only end what the [capture] holds (e.g. in tests). */
class NoWorkLapseRecorder(private val capture: WorkLapseCapture) : WorkLapseRecorder {
    override val isSupported = false
    override val state: StateFlow<WorkLapseRecorderState> = capture.state
    override fun start(id: String, camera: CameraFacing) = Unit
    override fun pause() = Unit
    override fun resume() = Unit
    override fun stop(): String? = capture.stop()
}
