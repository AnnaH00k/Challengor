package tech.hookin.challengor.worklapse

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import tech.hookin.challengor.data.AppClock
import tech.hookin.challengor.data.WorkLapseFrames
import tech.hookin.challengor.data.WorkLapseProgress
import tech.hookin.challengor.data.WorkLapseRepository
import tech.hookin.challengor.data.WorkLapseStorage
import tech.hookin.challengor.model.CameraFacing

/**
 * The platform-independent part of recording: when a frame is due, saving and halving the frames
 * (see [WorkLapseFrames]), pausing, and keeping the record's progress saved. Platform recorders only
 * run the camera and hand over a JPEG whenever [frameDue] says so.
 *
 * There is one per app process, so the service, the bubble and the notification see the same state.
 */
class WorkLapseCapture(
    private val repository: WorkLapseRepository,
    private val storage: WorkLapseStorage,
    private val clock: AppClock,
) {
    private val _state = MutableStateFlow(WorkLapseRecorderState())
    val state: StateFlow<WorkLapseRecorderState> = _state.asStateFlow()

    /** Held from [frameDue] until [saveFrame] is done, so frames are saved one at a time and in order. */
    private val saving = Mutex()

    /** Frames since the progress was last saved to the app data. */
    private var unsavedFrames = 0

    fun start(id: String, camera: CameraFacing) {
        _state.value = WorkLapseRecorderState(
            status = RecorderStatus.RECORDING,
            id = id,
            camera = camera,
            intervalMs = WorkLapseProgress().intervalMs,
            resumedAt = clock.nowMillis(),
        )
        unsavedFrames = 0
    }

    /**
     * Debug screenshots only: shows a recording that has been going for [recordedMs], without any
     * camera or record behind it. Stopping it saves nothing.
     */
    fun showDemoRecording(camera: CameraFacing, recordedMs: Long) {
        _state.value = WorkLapseRecorderState(
            status = RecorderStatus.RECORDING,
            id = DEMO_RECORDING_ID,
            camera = camera,
            intervalMs = WorkLapseProgress().intervalMs,
            recordedMs = recordedMs,
            resumedAt = clock.nowMillis(),
        )
        unsavedFrames = 0
    }

    /** [auto]: the app paused it on its own (iOS going to the background), not the user. */
    fun pause(auto: Boolean = false) {
        val now = clock.nowMillis()
        val paused = updateIf({ it.status == RecorderStatus.RECORDING }) {
            it.copy(status = RecorderStatus.PAUSED, recordedMs = it.elapsedMs(now), resumedAt = null, autoPaused = auto)
        } ?: return
        persist(paused)
    }

    fun resume() {
        updateIf({ it.status == RecorderStatus.PAUSED }) {
            it.copy(status = RecorderStatus.RECORDING, resumedAt = clock.nowMillis(), autoPaused = false)
        }
    }

    /**
     * Ends the recording: the record is saved as finished. A frame still being saved may land
     * after this; it is counted when the video is made, which reads the frames on the device.
     */
    fun stop(): String? {
        val current = _state.value
        val id = current.id ?: return null
        _state.value = WorkLapseRecorderState()
        repository.finish(id, current.progress, current.elapsedMs(clock.nowMillis()))
        return id
    }

    /**
     * Whether the platform should take a frame now. When `true`, it must call [saveFrame] next,
     * even with `null` if taking the frame failed. Cheap; can be called for every camera frame.
     */
    fun frameDue(): Boolean {
        val s = _state.value
        if (s.status != RecorderStatus.RECORDING) return false
        if (!WorkLapseFrames.isFrameDue(s.progress, s.elapsedMs(clock.nowMillis()))) return false
        return saving.tryLock()
    }

    /** Saves the frame asked for by [frameDue]: as the next frame, halving the frames when they are full. */
    suspend fun saveFrame(jpeg: ByteArray?) {
        try {
            val s = _state.value
            val id = s.id ?: return
            if (jpeg == null || !storage.writeFrame(id, s.progress.frameCount, jpeg)) return
            var progress = WorkLapseFrames.afterFrame(s.progress)
            val halving = progress.needsHalving
            if (halving) {
                storage.keepFrames(id, WorkLapseFrames.keptWhenHalving(progress.frameCount))
                progress = WorkLapseFrames.halved(progress)
            }
            // Stopped or a new recording while saving: leave that state alone.
            val updated = updateIf({ it.id == id }) { it.copy(frameCount = progress.frameCount, intervalMs = progress.intervalMs) } ?: return
            unsavedFrames++
            // The interval must be saved whenever it changes, or a recording finished after the app
            // was killed would get the wrong length; otherwise now and then is enough.
            if (halving || unsavedFrames >= SAVE_EVERY_FRAMES) persist(updated)
        } finally {
            saving.unlock()
        }
    }

    private fun persist(state: WorkLapseRecorderState) {
        val id = state.id ?: return
        unsavedFrames = 0
        repository.saveProgress(id, state.progress, state.elapsedMs(clock.nowMillis()))
    }

    /** Applies [transform] if [condition] holds; returns the new state, `null` if nothing changed. */
    private inline fun updateIf(
        condition: (WorkLapseRecorderState) -> Boolean,
        crossinline transform: (WorkLapseRecorderState) -> WorkLapseRecorderState,
    ): WorkLapseRecorderState? {
        var result: WorkLapseRecorderState? = null
        _state.update { s ->
            if (condition(s)) transform(s).also { result = it } else s.also { result = null }
        }
        return result
    }

    companion object {
        private const val SAVE_EVERY_FRAMES = 15

        /** The id of [showDemoRecording]'s recording; there is no record with it. */
        const val DEMO_RECORDING_ID = "demo-recording"
    }
}

private val WorkLapseRecorderState.progress: WorkLapseProgress
    get() = WorkLapseProgress(frameCount, intervalMs.takeIf { it > 0 } ?: WorkLapseProgress().intervalMs)
