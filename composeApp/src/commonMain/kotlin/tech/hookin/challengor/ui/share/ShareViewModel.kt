package tech.hookin.challengor.ui.share

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.decodeToImageBitmap
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.ui.uiStateOf

data class ShareUiState(
    /** `null` if the participation or challenge is gone. */
    val data: ShareCardData?,
    val format: ShareFormat = ShareFormat.STORY,
    val style: ShareCardStyle = ShareCardStyle.FOREST,
    /** Decoded day photos; always empty on the web (no photo storage). */
    val photos: List<ImageBitmap> = emptyList(),
    /** The photos are still being read; sharing waits so the image isn't missing them. */
    val loadingPhotos: Boolean = false,
) {
    val canShare: Boolean get() = data != null && !loadingPhotos
}

private data class Choice(val format: ShareFormat, val style: ShareCardStyle)

/** The share image of one challenge day, with the format and colours the user picks. */
class ShareViewModel(
    private val container: AppContainer,
    private val participationId: String,
    private val date: LocalDate,
) : ViewModel() {
    private val choice = MutableStateFlow(Choice(ShareFormat.STORY, ShareCardStyle.FOREST))
    /** `null` while loading. */
    private val photos = MutableStateFlow<List<ImageBitmap>?>(null)
    private val dataFlow = container.store.state.map { build(it) }

    val uiState = uiStateOf(
        combine(dataFlow, choice, photos) { data, ch, images ->
            ShareUiState(data, ch.format, ch.style, images.orEmpty(), loadingPhotos = images == null)
        },
        ShareUiState(build(container.store.current), loadingPhotos = true),
    )

    init {
        // Reloads the images only when the day's photos change.
        viewModelScope.launch {
            dataFlow.map { it?.photos.orEmpty() }.distinctUntilChanged().collect { list ->
                photos.value = null
                photos.value = withContext(Dispatchers.Default) {
                    list.mapNotNull { photo ->
                        runCatching { container.diary.imageOf(photo)?.decodeToImageBitmap() }.getOrNull()
                    }
                }
            }
        }
    }

    fun setFormat(format: ShareFormat) = choice.update { it.copy(format = format) }

    fun setStyle(style: ShareCardStyle) = choice.update { it.copy(style = style) }

    private fun build(state: LocalState): ShareCardData? =
        state.shareCardData(participationId, date, container.clock.today())
}
