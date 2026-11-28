package tech.hookin.challengor.ui.screens.worklapse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.WorkLapseFrames
import tech.hookin.challengor.data.challengeOfParticipation
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.ui.uiStateOf
import tech.hookin.challengor.ui.utils.safeFileName

/** Making the video: running ([progress] 0..1), done ([path] to play) or failed. */
data class WorkLapseVideo(
    val progress: Float? = null,
    val path: String? = null,
    val failed: Boolean = false,
)

data class WorkLapseUiState(
    /** `null` if the recording was deleted or never existed. */
    val record: WorkTimelapse? = null,
    val challengeTitle: String = "",
    val taskTitle: String = "",
    val video: WorkLapseVideo = WorkLapseVideo(),
) {
    /** How long the video plays, from the frames saved so far. */
    val videoSeconds: Float get() = WorkLapseFrames.videoSeconds(record?.frameCount ?: 0)

    fun videoFileName(): String = "${safeFileName(challengeTitle)}-work-timelapse.mp4"
}

/**
 * One work timelapse: makes its video once the recording was stopped (again whenever the user's
 * ad-free status changes the watermark), and saves, shares or deletes it.
 */
class WorkLapseViewModel(
    private val container: AppContainer,
    private val id: String,
) : ViewModel() {
    private val repo = container.workLapses
    private val video = MutableStateFlow(WorkLapseVideo())

    val uiState = uiStateOf(
        combine(container.store.state, video, ::build),
        build(container.store.current, video.value),
    )

    init {
        // Users with ads get the watermark; going ad-free makes the video again without it.
        viewModelScope.launch {
            combine(
                container.entitlements.entitlements.map { !it.adFree }.distinctUntilChanged(),
                container.store.state.map { s -> s.workTimelapses.find { it.id == id }?.let { it.finished && !it.deleted } == true }
                    .distinctUntilChanged(),
            ) { watermark, finished -> watermark to finished }
                .collect { (watermark, finished) -> if (finished) makeVideo(watermark) }
        }
    }

    private suspend fun makeVideo(watermark: Boolean) {
        video.value = WorkLapseVideo(progress = 0f)
        val bytes = repo.exportVideo(id, watermark) { p -> video.update { if (it.progress != null) it.copy(progress = p) else it } }
        video.value = if (bytes == null) WorkLapseVideo(failed = true) else WorkLapseVideo(path = repo.videoPath(id))
    }

    /** The video file for saving or sharing; reuses the one made for playing. */
    suspend fun videoBytes(): ByteArray? = repo.exportVideo(id, !container.entitlements.entitlements.value.adFree)

    suspend fun delete(): Boolean = repo.delete(id)

    private fun build(state: LocalState, video: WorkLapseVideo): WorkLapseUiState {
        val record = state.workTimelapses.find { it.id == id && !it.deleted } ?: return WorkLapseUiState()
        val challenge = state.challengeOfParticipation(record.participationId)
        return WorkLapseUiState(
            record = record,
            challengeTitle = challenge?.title.orEmpty(),
            taskTitle = state.tasks.find { it.id == record.taskId }?.title.orEmpty(),
            video = video,
        )
    }
}
