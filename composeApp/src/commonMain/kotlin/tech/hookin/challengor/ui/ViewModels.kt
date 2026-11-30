package tech.hookin.challengor.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.LocalStore

/** Gives screens access to the repositories without passing them through every call. */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }

/**
 * Maps the local state to a screen's UI state and keeps it up to date. Updates are worked out off
 * the main thread, so a change (e.g. ticking off a task) never waits for every screen's state.
 *
 * [started] is [SharingStarted.Eagerly] for screens that read `uiState.value` in their actions;
 * tabs that stay alive while hidden pass [WhileShown] so they don't recompute in the background.
 */
fun <T> ViewModel.uiStateOf(
    store: LocalStore,
    started: SharingStarted = SharingStarted.Eagerly,
    build: (LocalState) -> T,
): StateFlow<T> = uiStateOf(store.state.map(build), build(store.current), started)

/** Like [uiStateOf], for UI state that also depends on screen-local inputs such as a search query. */
fun <T> ViewModel.uiStateOf(flow: Flow<T>, initial: T, started: SharingStarted = SharingStarted.Eagerly): StateFlow<T> =
    flow.flowOn(Dispatchers.Default).stateIn(viewModelScope, started, initial)

/** For tabs kept alive while another one shows: follows the data only while shown (and briefly after, for rotation). */
val WhileShown: SharingStarted = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000)
