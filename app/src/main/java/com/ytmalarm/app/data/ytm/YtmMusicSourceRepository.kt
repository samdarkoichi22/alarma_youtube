package com.ytmalarm.app.data.ytm

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.StreamExtractor
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.response.AccountMenuResponse
import com.metrolist.innertubex.pages.EpisodeItem
import com.metrolist.innertubex.pages.PageContinuation
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.metrolist.innertubex.pages.browsePage
import com.metrolist.innertubex.pages.moreItems
import com.metrolist.innertubex.pages.moreSections
import com.metrolist.innertubex.pages.playlistPage
import com.ytmalarm.app.core.database.dao.PlaylistDao
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.network.NetworkMonitor
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.YtmSession
import com.ytmalarm.app.service.di.IoDispatcher
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [MusicSourceRepository] sobre InnerTubeX `v0.14.0`.
 *
 * - La sesión (cookie) se lee siempre de [SessionStore] (cifrado) y se aplica al cliente
 *   compartido solo cuando cambia.
 * - Ninguna cookie, token ni URL firmada se registra; toda excepción se sanitiza con
 *   [toMusicSourceError] (sin `cause`).
 */
@Singleton
class YtmMusicSourceRepository @Inject constructor(
    private val innerTube: InnerTube,
    private val streamExtractor: StreamExtractor,
    private val sessionStore: SessionStore,
    private val playlistDao: PlaylistDao,
    private val networkMonitor: NetworkMonitor,
    private val clock: Clock,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : MusicSourceRepository {

    private val sessionMutex = Mutex()
    private var appliedCookie: String? = null

    override fun observeCachedPlaylists(): Flow<List<CachedPlaylistEntity>> = playlistDao.observeAll()

    override suspend fun syncUserPlaylists(): List<CachedPlaylistEntity> = guarded {
        requireValidatedInternet()
        ensureSession()
        val account = probeAccount()
        account.profile?.let { sessionStore.updateProfile(it) }

        val library = fetchLibraryPlaylists()
        // Con sesión inválida YouTube suele responder 200 con una biblioteca vacía.
        if (library.isEmpty() && !account.isSignedIn) throw MusicSourceError.SessionExpired()

        val now = clock.millis()
        val entities = library
            .filterNot { it.playlistId in EXCLUDED_PLAYLIST_IDS }
            .map { item ->
                CachedPlaylistEntity(
                    playlistId = item.playlistId,
                    title = item.title,
                    trackCount = PlaylistSubtitleParser.parseTrackCount(item.subtitle),
                    thumbnailUrl = item.thumbnail,
                    lastSyncedEpochMs = now,
                )
            }
            .toMutableList()
        if (entities.none { it.playlistId == LIKED_MUSIC_PLAYLIST_ID }) {
            // "Música que me gusta" siempre existe; algunas bibliotecas no la listan como tarjeta.
            entities.add(0, CachedPlaylistEntity(LIKED_MUSIC_PLAYLIST_ID, LIKED_MUSIC_TITLE, 0, null, now))
        }
        playlistDao.replaceAll(entities)
        entities
    }

    override suspend fun refreshAccountProfile(): AccountProfile = guarded {
        requireValidatedInternet()
        ensureSession()
        val profile = probeAccount().profile ?: throw MusicSourceError.SessionExpired()
        sessionStore.updateProfile(profile)
        profile
    }

    override suspend fun getPlaylistTracks(playlistId: String, maxTracks: Int): List<MusicTrack> = guarded {
        val limit = maxTracks.coerceAtLeast(1)
        requireValidatedInternet()
        ensureSession()
        val page = innerTube.playlistPage(playlistId, setLogin = true)
            ?: throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.PLAYLIST_UNREADABLE)

        val tracks = ArrayList<MusicTrack>()
        collectTracks(page.items.items, tracks)
        var continuation: PageContinuation? = page.items.continuation
        val seen = HashSet<String>()
        var requests = 0
        while (continuation != null && tracks.size < limit && requests < MAX_CONTINUATION_REQUESTS) {
            if (!seen.add(continuation.token)) break
            requests++
            val next = innerTube.moreItems(continuation, setLogin = true)
            collectTracks(next.items, tracks)
            continuation = next.continuation
        }

        if (tracks.isEmpty()) throw MusicSourceError.EmptyPlaylist()
        val result = if (tracks.size > limit) tracks.subList(0, limit).toList() else tracks
        if (continuation == null) refreshCachedTrackCount(playlistId, result.size)
        result
    }

    override suspend fun resolveAudioStream(videoId: String): AudioStream = guarded {
        if (!VIDEO_ID_REGEX.matches(videoId)) {
            throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.INVALID_VIDEO_ID)
        }
        requireValidatedInternet()
        ensureSession()
        val stream = withContext(ioDispatcher) {
            streamExtractor.extract(
                videoId = videoId,
                hints = EXOPLAYER_AUDIO_HINTS,
                audioQuality = AudioQuality.HIGH,
            )
        } ?: throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.NO_PLAYABLE_STREAM)

        if (stream.audioUrl.isBlank()) {
            throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.NO_PLAYABLE_STREAM)
        }
        AudioStream(
            videoId = videoId,
            url = stream.audioUrl,
            headers = stream.headers,
            expiresAtEpochMs = stream.expiresAt?.toEpochMilliseconds(),
            mimeType = stream.mimeType,
            codecs = stream.codecs,
            bitrate = stream.bitrate,
            loudnessDb = stream.loudnessDb,
        )
    }

    override suspend fun signOut() {
        sessionMutex.withLock {
            sessionStore.clear()
            playlistDao.clearAll()
            innerTube.replaceSession(
                cookie = null,
                visitorData = null,
                dataSyncId = null,
                authUser = "0",
                useLoginForBrowse = false,
            )
            appliedCookie = null
        }
    }

    // region sesión

    private fun requireValidatedInternet() {
        if (!networkMonitor.hasValidatedInternet()) throw MusicSourceError.NoNetwork()
    }

    private suspend fun ensureSession(): YtmSession = sessionMutex.withLock {
        val session = sessionStore.load() ?: throw MusicSourceError.SessionExpired()
        if (session.cookie != appliedCookie) {
            innerTube.replaceSession(
                cookie = session.cookie,
                visitorData = null,
                dataSyncId = null,
                authUser = "0",
                useLoginForBrowse = true,
            )
            appliedCookie = session.cookie
        }
        session
    }

    private class AccountProbe(val profile: AccountProfile?, val isSignedIn: Boolean)

    /**
     * Consulta el menú de cuenta. 401/403 → [MusicSourceError.SessionExpired]; si la respuesta
     * no se puede interpretar se considera "desconocido" y no bloquea la sincronización.
     */
    private suspend fun probeAccount(): AccountProbe {
        val response = innerTube.accountMenu(YouTubeClient.WEB_REMIX)
        val status = response.status.value
        if (status == 401 || status == 403) throw MusicSourceError.SessionExpired()
        if (status !in 200..299) return AccountProbe(profile = null, isSignedIn = true)

        val header = try {
            response.body<AccountMenuResponse>()
                .actions.firstNotNullOfOrNull { it.openPopupAction?.popup?.multiPageMenuRenderer?.header?.activeAccountHeaderRenderer }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return AccountProbe(profile = null, isSignedIn = true)
        }
        if (header == null) return AccountProbe(profile = null, isSignedIn = false)

        val info = header.toAccountInfo()
        return AccountProbe(
            profile = AccountProfile(name = info.name, email = info.email, avatarUrl = info.thumbnailUrl),
            isSignedIn = true,
        )
    }

    // endregion

    // region lectura de biblioteca y playlists

    private suspend fun fetchLibraryPlaylists(): List<PlaylistItem> {
        val found = LinkedHashMap<String, PlaylistItem>()
        val pending = ArrayDeque<PendingContinuation>()

        fun collect(items: List<YTItem>) {
            items.filterIsInstance<PlaylistItem>().forEach { found.putIfAbsent(it.playlistId, it) }
        }

        val first = innerTube.browsePage(LIBRARY_PLAYLISTS_BROWSE_ID, setLogin = true)
        first.sections.forEach { section ->
            collect(section.items)
            section.continuation?.let { pending.addLast(PendingContinuation(it, pageLevel = false)) }
        }
        first.continuation?.let { pending.addLast(PendingContinuation(it, pageLevel = true)) }

        val seen = HashSet<String>()
        var requests = 0
        while (pending.isNotEmpty() && requests < MAX_CONTINUATION_REQUESTS) {
            val next = pending.removeFirst()
            if (!seen.add(next.token.token)) continue
            requests++
            if (next.pageLevel) {
                val page = innerTube.moreSections(next.token, setLogin = true)
                page.sections.forEach { section ->
                    collect(section.items)
                    section.continuation?.let { pending.addLast(PendingContinuation(it, pageLevel = false)) }
                }
                page.continuation?.let { pending.addLast(PendingContinuation(it, pageLevel = true)) }
            } else {
                val page = innerTube.moreItems(next.token, setLogin = true)
                collect(page.items)
                page.continuation?.let { pending.addLast(PendingContinuation(it, pageLevel = false)) }
            }
        }
        return found.values.toList()
    }

    private class PendingContinuation(val token: PageContinuation, val pageLevel: Boolean)

    private fun collectTracks(items: List<YTItem>, into: MutableList<MusicTrack>) {
        items.forEach { item ->
            when (item) {
                is SongItem -> into.add(
                    MusicTrack(
                        videoId = item.id,
                        title = item.title,
                        artist = item.artists.joinToString(", ") { it.name },
                        thumbnailUrl = item.thumbnail,
                        durationSeconds = item.durationSeconds,
                    ),
                )
                is EpisodeItem -> into.add(
                    MusicTrack(
                        videoId = item.id,
                        title = item.title,
                        artist = item.author?.name.orEmpty(),
                        thumbnailUrl = item.thumbnail,
                        durationSeconds = item.durationSeconds,
                    ),
                )
                else -> Unit
            }
        }
    }

    /** Mejora el conteo aproximado del subtítulo con el número real de pistas recién leído. */
    private suspend fun refreshCachedTrackCount(playlistId: String, trackCount: Int) {
        try {
            val cached = playlistDao.getById(playlistId) ?: return
            if (cached.trackCount != trackCount) {
                playlistDao.upsertAll(listOf(cached.copy(trackCount = trackCount)))
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Es solo una optimización de caché; no debe fallar la lectura de pistas.
        }
    }

    // endregion

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MusicSourceError) {
        throw error
    } catch (error: Exception) {
        throw error.toMusicSourceError()
    }

    private companion object {
        const val LIBRARY_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
        const val LIKED_MUSIC_PLAYLIST_ID = "LM"
        const val LIKED_MUSIC_TITLE = "Música que me gusta"
        const val MAX_CONTINUATION_REQUESTS = 10

        /** "Episodios para más tarde" no contiene música. */
        val EXCLUDED_PLAYLIST_IDS = setOf("SE")
        val VIDEO_ID_REGEX = Regex("[A-Za-z0-9_-]{11}")

        /**
         * Solo audio reproducible directamente por ExoPlayer (adaptativo M4A/Opus, HLS vía
         * `media3-exoplayer-hls` o progresivo como último recurso): excluye SABR y clientes que
         * exigen rangos HTTP acotados con DataSource personalizado.
         */
        val EXOPLAYER_AUDIO_HINTS: ContentHints = ContentHints(wantVideo = false).withStreamCapabilities(
            allowHls = true,
            allowSabr = false,
            allowBoundedRange = false,
            allowProgressive = true,
            allowWebmVideo = true,
        )
    }
}
