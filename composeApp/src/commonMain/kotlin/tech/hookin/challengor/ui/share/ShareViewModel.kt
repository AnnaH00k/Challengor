package tech.hookin.challengor.ui.share

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.decodeToImageBitmap
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.uiStateOf

/** What a share image is about: one day, or the whole challenge so far. */
enum class ShareScope(val label: String) {
    DAY("This day"),
    JOURNEY("Whole journey"),
}

data class ShareUiState(
    /** `null` if the participation or challenge is gone. */
    val data: ShareCardData?,
    /** The whole run so far; `null` if the participation or challenge is gone. */
    val journey: JourneyCardData? = null,
    val scope: ShareScope = ShareScope.DAY,
    val format: ShareFormat = ShareFormat.STORY,
    val style: ShareCardStyle = ShareCardStyle.FOREST,
    /** Decoded photos of the chosen [scope]; always empty on the web (no photo storage). */
    val photos: List<ImageBitmap> = emptyList(),
    /** The photos are still being read; sharing waits so the image isn't missing them. */
    val loadingPhotos: Boolean = false,
) {
    /** The chosen [scope] has something to show. */
    val hasContent: Boolean get() = if (scope == ShareScope.JOURNEY) journey != null else data != null

    val canShare: Boolean get() = hasContent && !loadingPhotos

    /** File name of the exported image of the chosen [scope], `null` without content. */
    val fileName: String?
        get() = if (scope == ShareScope.JOURNEY) journey?.fileName() else data?.fileName()
}

private data class Choice(val scope: ShareScope, val format: ShareFormat, val style: ShareCardStyle)

/** Both share images of the participation, built from the same state. */
private data class Content(val day: ShareCardData?, val journey: JourneyCardData?) {
    fun photosOf(scope: ShareScope): List<ProgressPhoto> =
        (if (scope == ShareScope.JOURNEY) journey?.photos else day?.photos).orEmpty()
}

/**
 * The share image of one challenge day or of the whole run so far ([initialScope] first), with
 * the format and colours the user picks.
 */
class ShareViewModel(
    private val container: AppContainer,
    private val participationId: String,
    private val date: LocalDate,
    initialScope: ShareScope = ShareScope.DAY,
) : ViewModel() {
    private val choice = MutableStateFlow(Choice(initialScope, ShareFormat.STORY, ShareCardStyle.FOREST))
    /** `null` while loading. */
    private val photos = MutableStateFlow<List<ImageBitmap>?>(null)
    private val contentFlow = container.store.state.map { build(it) }

    val uiState = uiStateOf(
        combine(contentFlow, choice, photos) { content, ch, images ->
            ShareUiState(
                content.day, content.journey, ch.scope, ch.format, ch.style,
                images.orEmpty(), loadingPhotos = images == null,
            )
        },
        build(container.store.current).let { ShareUiState(it.day, it.journey, initialScope, loadingPhotos = true) },
    )

    init {
        // Reloads the images only when the photos of the chosen scope change.
        viewModelScope.launch {
            combine(contentFlow, choice) { content, ch -> content.photosOf(ch.scope) }
                .distinctUntilChanged()
                .collectLatest { list ->
                    photos.value = null
                    photos.value = withContext(Dispatchers.Default) {
                        list.mapNotNull { photo ->
                            runCatching { container.diary.imageOf(photo)?.decodeToImageBitmap() }.getOrNull()
                        }
                    }
                }
        }
    }

    fun setScope(scope: ShareScope) = choice.update { it.copy(scope = scope) }

    fun setFormat(format: ShareFormat) = choice.update { it.copy(format = format) }

    fun setStyle(style: ShareCardStyle) = choice.update { it.copy(style = style) }

    private fun build(state: LocalState): Content {
        val today = container.clock.today()
        return Content(state.shareCardData(participationId, date, today), state.journeyCardData(participationId, today))
    }
}
