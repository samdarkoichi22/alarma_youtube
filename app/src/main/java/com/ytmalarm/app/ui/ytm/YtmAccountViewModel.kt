package com.ytmalarm.app.ui.ytm

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.SessionStoreException
import com.ytmalarm.app.core.security.YtmSession
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import com.ytmalarm.app.data.ytm.MusicTrack
import com.ytmalarm.app.data.ytm.YtmCookies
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
import java.time.Clock
import javax.inject.Inject

@Immutable
sealed interface YtmConnection {
    data object Loading : YtmConnection
    data object Disconnected : YtmConnection
    data class Connected(val profile: AccountProfile?, val sessionExpired: Boolean) : YtmConnection
}

/** Resultado de la última operación para mostrar bajo los botones (sin datos sensibles). */
@Immutable
sealed interface AccountMessage {
    data class SyncSucceeded(val playlistCount: Int) : AccountMessage
    data object LoginSaved : AccountMessage
    data object StorageFailed : AccountMessage
    data object InvalidLogin : AccountMessage
    data class Failed(val error: MusicSourceError) : AccountMessage
}

@Immutable
sealed interface PlaylistPreview {
    val playlistTitle: String

    data class Loading(override val playlistTitle: String) : PlaylistPreview
    data class Loaded(
        override val playlistTitle: String,
        val tracks: List<MusicTrack>,
    ) : PlaylistPreview
    data class Failed(override val playlistTitle: String, val error: MusicSourceError) : PlaylistPreview
}

@Immutable
data class YtmAccountUiState(
    val connection: YtmConnection = YtmConnection.Loading,
    val cachedPlaylistCount: Int = 0,
    val lastSyncedEpochMs: Long? = null,
    val isSyncing: Boolean = false,
    val message: AccountMessage? = null,
    val preview: PlaylistPreview? = null,
)

@HiltViewModel
class YtmAccountViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val repository: MusicSourceRepository,
    private val clock: Clock,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalState())
    private var syncJob: Job? = null
    private var previewJob: Job? = null

    val uiState: StateFlow<YtmAccountUiState> = combine(
        sessionStore.observe(),
        repository.observeCachedPlaylists(),
        localState,
    ) { session, playlists, local ->
        YtmAccountUiState(
            connection = if (session == null) {
                YtmConnection.Disconnected
            } else {
                YtmConnection.Connected(profile = session.profile, sessionExpired = local.sessionExpired)
            },
            cachedPlaylistCount = playlists.size,
            lastSyncedEpochMs = playlists.maxOfOrNull { it.lastSyncedEpochMs },
            isSyncing = local.isSyncing,
            message = local.message,
            preview = local.preview,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = YtmAccountUiState(),
    )

    /** Recibe el header `Cookie` del WebView: lo guarda cifrado y sincroniza las playlists. */
    fun onLoginCookiesCaptured(cookieHeader: String) {
        if (!YtmCookies.hasAuthCookie(cookieHeader)) {
            localState.update { it.copy(message = AccountMessage.InvalidLogin) }
            return
        }
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            localState.update { it.copy(isSyncing = true, message = null, preview = null) }
            try {
                sessionStore.save(
                    YtmSession(cookie = cookieHeader, savedAtEpochMs = clock.millis()),
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStoreException) {
                localState.update { it.copy(isSyncing = false, message = AccountMessage.StorageFailed) }
                return@launch
            }
            localState.update { it.copy(sessionExpired = false, message = AccountMessage.LoginSaved) }
            runSync()
        }
    }

    fun syncNow() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            localState.update { it.copy(isSyncing = true, message = null) }
            runSync()
        }
    }

    fun signOut() {
        syncJob?.cancel()
        previewJob?.cancel()
        viewModelScope.launch {
            try {
                repository.signOut()
                localState.value = LocalState()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                localState.update { it.copy(message = AccountMessage.StorageFailed) }
            }
        }
    }

    /** Carga las pistas de una playlist para comprobar que la integración funciona de extremo a extremo. */
    fun previewPlaylist(playlist: CachedPlaylistEntity) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            localState.update { it.copy(preview = PlaylistPreview.Loading(playlist.title)) }
            val preview = try {
                PlaylistPreview.Loaded(playlist.title, repository.getPlaylistTracks(playlist.playlistId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MusicSourceError) {
                if (error is MusicSourceError.SessionExpired) {
                    localState.update { it.copy(sessionExpired = true) }
                }
                PlaylistPreview.Failed(playlist.title, error)
            }
            localState.update { it.copy(preview = preview) }
        }
    }

    fun dismissPreview() {
        previewJob?.cancel()
        localState.update { it.copy(preview = null) }
    }

    private suspend fun runSync() {
        try {
            val playlists = repository.syncUserPlaylists()
            localState.update {
                it.copy(
                    isSyncing = false,
                    sessionExpired = false,
                    message = AccountMessage.SyncSucceeded(playlists.size),
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MusicSourceError) {
            localState.update {
                it.copy(
                    isSyncing = false,
                    sessionExpired = it.sessionExpired || error is MusicSourceError.SessionExpired,
                    message = AccountMessage.Failed(error),
                )
            }
        }
    }

    private data class LocalState(
        val isSyncing: Boolean = false,
        val sessionExpired: Boolean = false,
        val message: AccountMessage? = null,
        val preview: PlaylistPreview? = null,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
