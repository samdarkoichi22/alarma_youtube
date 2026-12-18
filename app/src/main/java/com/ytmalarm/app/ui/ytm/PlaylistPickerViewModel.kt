package com.ytmalarm.app.ui.ytm

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Motivo por el que la última recarga remota no se pudo completar. */
enum class PickerRefreshError { SESSION_EXPIRED, NO_NETWORK, OTHER }

@Immutable
data class PlaylistPickerUiState(
    val playlists: List<CachedPlaylistEntity> = emptyList(),
    val hasSession: Boolean = true,
    val isRefreshing: Boolean = false,
    val refreshError: PickerRefreshError? = null,
) {
    /** Hay caché que mostrar pero no se pudo actualizar desde YouTube Music. */
    val isShowingOfflineCache: Boolean
        get() = playlists.isNotEmpty() && refreshError != null && refreshError != PickerRefreshError.SESSION_EXPIRED
}

@HiltViewModel
class PlaylistPickerViewModel @Inject constructor(
    private val repository: MusicSourceRepository,
    sessionStore: SessionStore,
) : ViewModel() {

    private val refreshState = MutableStateFlow(RefreshState())
    private var refreshJob: Job? = null

    val uiState: StateFlow<PlaylistPickerUiState> = combine(
        repository.observeCachedPlaylists(),
        sessionStore.observe(),
        refreshState,
    ) { playlists, session, refresh ->
        PlaylistPickerUiState(
            playlists = playlists,
            hasSession = session != null,
            isRefreshing = refresh.isRefreshing,
            refreshError = refresh.error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = PlaylistPickerUiState(),
    )

    /** Recarga desde YouTube Music; si falla, la UI sigue mostrando la caché de Room. */
    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            refreshState.value = RefreshState(isRefreshing = true)
            val error = try {
                repository.syncUserPlaylists()
                null
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MusicSourceError) {
                error.toPickerError()
            }
            refreshState.update { it.copy(isRefreshing = false, error = error) }
        }
    }

    private fun MusicSourceError.toPickerError(): PickerRefreshError = when (this) {
        is MusicSourceError.SessionExpired -> PickerRefreshError.SESSION_EXPIRED
        is MusicSourceError.NoNetwork -> PickerRefreshError.NO_NETWORK
        is MusicSourceError.EmptyPlaylist,
        is MusicSourceError.ExtractionFailed,
        -> PickerRefreshError.OTHER
    }

    private data class RefreshState(
        val isRefreshing: Boolean = false,
        val error: PickerRefreshError? = null,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
