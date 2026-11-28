package tech.hookin.challengor.ui.screens.timelapse

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.SaveTimelapseResult
import tech.hookin.challengor.data.TimelapseError
import tech.hookin.challengor.data.challengeOfParticipation
import tech.hookin.challengor.data.timelapsePhotosOf
import tech.hookin.challengor.model.DEFAULT_TIMELAPSE_FPS
import tech.hookin.challengor.model.MIN_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.clampTimelapseFps
import tech.hookin.challengor.ui.share.ShareFormat
import tech.hookin.challengor.ui.uiStateOf
import tech.hookin.challengor.ui.utils.safeFileName

/** A diary day a timelapse can be shown on. */
data class AttachDay(val date: LocalDate, val dayNumber: Int)

data class TimelapseEditorUiState(
    /** `null` if the participation or challenge is gone. */
    val challengeTitle: String? = null,
    /** Photos that can be frames, oldest first. */
    val photos: List<ProgressPhoto> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val fps: Float = DEFAULT_TIMELAPSE_FPS,
    /** The saved timelapse; `null` while it's a new, unsaved one. */
    val saved: Timelapse? = null,
    /** Frames or speed differ from what's saved. */
    val dirty: Boolean = true,
    val attachDays: List<AttachDay> = emptyList(),
    val exportSupported: Boolean = false,
    /** The challenge creator turned photos off: no new timelapses, existing ones can still be edited. */
    val photosOff: Boolean = false,
) {
    /** The chosen frames in playing order. */
    val frames: List<ProgressPhoto> get() = photos.filter { it.id in selectedIds }

    val canSave: Boolean get() = (saved != null || !photosOff) && frames.size >= MIN_TIMELAPSE_FRAMES

    val attachedDay: AttachDay? get() = saved?.attachedDate?.let { date -> attachDays.find { it.date == date } }

    fun videoFileName(): String = "${safeFileName(challengeTitle.orEmpty())}-collage.mp4"
}

/** What the editor is changing, before it's saved. */
private data class Draft(val selectedIds: Set<String>?, val fps: Float?, val savedId: String?)

/**
 * Creates or edits one timelapse of [participationId]: which photos are frames, the speed, the
 * diary day and the video export. A new timelapse is only stored once it's saved.
 */
class TimelapseEditorViewModel(
    private val container: AppContainer,
    private val participationId: String,
    timelapseId: String?,
) : ViewModel() {
    private val repo = container.timelapses
    private val draft = MutableStateFlow(Draft(selectedIds = null, fps = null, savedId = timelapseId))

    val uiState = uiStateOf(
        combine(container.store.state, draft, ::build),
        build(container.store.current, draft.value),
    )

    fun toggle(photoId: String) = draft.update { d ->
        val current = d.selectedIds ?: uiState.value.selectedIds
        d.copy(selectedIds = if (photoId in current) current - photoId else current + photoId)
    }

    fun selectAll() = draft.update { it.copy(selectedIds = uiState.value.photos.mapTo(HashSet()) { p -> p.id }) }

    fun selectNone() = draft.update { it.copy(selectedIds = emptySet()) }

    fun setFps(fps: Float) = draft.update { it.copy(fps = clampTimelapseFps(fps)) }

    /** Stores the timelapse (creates it the first time). Returns the error, `null` on success. */
    suspend fun save(): TimelapseError? {
        val state = uiState.value
        val savedId = draft.value.savedId
        val result = if (savedId == null) {
            repo.create(participationId, state.selectedIds, state.fps)
        } else {
            repo.update(savedId, state.selectedIds, state.fps)
        }
        return when (result) {
            is SaveTimelapseResult.Saved -> {
                draft.value = Draft(selectedIds = null, fps = null, savedId = result.timelapse.id)
                null
            }
            is SaveTimelapseResult.Failed -> result.error
        }
    }

    /** Saves pending changes first, then shows it on [date] (or nowhere). */
    suspend fun attach(date: LocalDate?): Boolean {
        if (uiState.value.dirty && save() != null) return false
        val id = draft.value.savedId ?: return false
        return repo.attach(id, date)
    }

    /**
     * Saves pending changes first, then encodes the video in [format]; `null` if that failed.
     * Users with ads get the Challengor watermark in the video.
     */
    suspend fun exportVideo(format: ShareFormat): ByteArray? {
        if (uiState.value.dirty && save() != null) return null
        val id = draft.value.savedId ?: return null
        val watermark = !container.entitlements.entitlements.value.adFree
        return repo.exportVideo(id, format.widthPx, format.heightPx, watermark)
    }

    suspend fun delete(): Boolean {
        val id = draft.value.savedId ?: return true
        return repo.delete(id)
    }

    private fun build(state: LocalState, draft: Draft): TimelapseEditorUiState {
        val participation = state.participations.find { it.id == participationId }
        val challenge = state.challengeOfParticipation(participationId)
        if (participation == null || challenge == null) return TimelapseEditorUiState()
        val photos = state.timelapsePhotosOf(participationId)
        val photoIds = photos.mapTo(HashSet()) { it.id }
        val saved = draft.savedId?.let { id -> state.timelapses.find { it.id == id && !it.deleted } }
        val savedIds = saved?.photoIds?.toSet()
        val selected = (draft.selectedIds ?: savedIds ?: photos.mapTo(HashSet()) { it.id })
            .filterTo(HashSet()) { it in photoIds }
        val fps = draft.fps ?: saved?.fps ?: DEFAULT_TIMELAPSE_FPS

        val today = container.clock.today()
        val lastDay = minOf(today, participation.endDate)
        val days = if (lastDay < participation.startDate) {
            emptyList()
        } else {
            (0..participation.startDate.daysUntil(lastDay)).map { back ->
                val date = lastDay.minus(back, DateTimeUnit.DAY)
                AttachDay(date, participation.startDate.daysUntil(date) + 1)
            }
        }

        return TimelapseEditorUiState(
            challengeTitle = challenge.title,
            photos = photos,
            selectedIds = selected,
            fps = fps,
            saved = saved,
            // Photos deleted since saving don't count as a change.
            dirty = saved == null || fps != saved.fps || selected != savedIds.orEmpty().filterTo(HashSet()) { it in photoIds },
            attachDays = days,
            exportSupported = repo.exportSupported,
            photosOff = !challenge.photosEnabled,
        )
    }
}
