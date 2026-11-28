package tech.hookin.challengor.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.isSafeId

/** A diary entry to start right away, e.g. from the note or camera button of the Live Activity. */
data class DiaryRequest(val participationId: String, val date: LocalDate, val kind: Kind) {
    enum class Kind { NOTE, PHOTO }
}

/** Requests from outside the UI, e.g. a tapped notification, for screens that are already showing. */
object AppLinks {
    private val _openToday = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Show today on the Today tab. */
    val openToday: SharedFlow<Unit> = _openToday.asSharedFlow()

    private val _diary = MutableStateFlow<DiaryRequest?>(null)

    /** A diary entry waiting for Today to open it; kept until [consumeDiary], so a cold start doesn't lose it. */
    val diary: StateFlow<DiaryRequest?> = _diary.asStateFlow()

    fun openToday() {
        _openToday.tryEmit(Unit)
    }

    fun openDiary(request: DiaryRequest) {
        _diary.value = request
        openToday()
    }

    fun consumeDiary() {
        _diary.value = null
    }

    /**
     * Opens a `challengor://` link: `challengor://today`, or
     * `challengor://diary?kind=note|photo&p=<participation id>&d=<yyyy-mm-dd>`.
     * Anything else (or with bad values) just opens Today.
     */
    fun open(url: String) {
        val rest = url.removePrefix("$SCHEME://")
        if (rest == url) return
        val host = rest.substringBefore('?')
        val params = rest.substringAfter('?', "").split('&').mapNotNull {
            val (key, value) = it.split('=', limit = 2).takeIf { parts -> parts.size == 2 } ?: return@mapNotNull null
            key to value
        }.toMap()
        if (host == "diary") {
            val kind = when (params["kind"]) {
                "note" -> DiaryRequest.Kind.NOTE
                "photo" -> DiaryRequest.Kind.PHOTO
                else -> null
            }
            val participationId = params["p"]?.takeIf(::isSafeId)
            val date = params["d"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (kind != null && participationId != null && date != null) {
                openDiary(DiaryRequest(participationId, date, kind))
                return
            }
        }
        openToday()
    }

    const val SCHEME = "challengor"
}
