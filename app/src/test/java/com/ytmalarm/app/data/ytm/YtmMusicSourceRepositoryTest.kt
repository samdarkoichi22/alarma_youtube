package com.ytmalarm.app.data.ytm

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.StreamExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.ytmalarm.app.core.database.dao.PlaylistDao
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.network.NetworkMonitor
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.YtmSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class YtmMusicSourceRepositoryTest {

    private val fixedClock = Clock.fixed(Instant.parse("2026-06-01T07:00:00Z"), ZoneOffset.UTC)
    private val validSession = YtmSession(
        cookie = "SID=abc; SAPISID=secret-sapisid-token",
        savedAtEpochMs = 1_000L,
    )

    @Test
    fun syncUserPlaylists_whenOffline_throwsNoNetworkImmediately() = runTest {
        var httpCalls = 0
        withRepository(
            hasInternet = false,
            initialSession = validSession,
            handler = {
                httpCalls++
                jsonResponse("{}")
            },
        ) { repo, _, _ ->
            val error = runCatching { repo.syncUserPlaylists() }.exceptionOrNull()

            assertTrue(error is MusicSourceError.NoNetwork)
            assertEquals(0, httpCalls)
        }
    }

    @Test
    fun syncUserPlaylists_withoutSession_throwsSessionExpired() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = null,
            handler = { jsonResponse("{}") },
        ) { repo, _, _ ->
            val error = runCatching { repo.syncUserPlaylists() }.exceptionOrNull()

            assertTrue(error is MusicSourceError.SessionExpired)
        }
    }

    @Test
    fun syncUserPlaylists_onHttp401_throwsSessionExpired() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { request ->
                when {
                    request.url.encodedPath.endsWith("account_menu") ->
                        respond("", HttpStatusCode.Unauthorized)
                    else -> jsonResponse("{}")
                }
            },
        ) { repo, _, _ ->
            val error = runCatching { repo.syncUserPlaylists() }.exceptionOrNull()

            assertTrue(error is MusicSourceError.SessionExpired)
        }
    }

    @Test
    fun syncUserPlaylists_savesProfileFiltersEpisodesAndAddsLikedMusicFallback() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { request ->
                when {
                    request.url.encodedPath.endsWith("sw.js_data") ->
                        jsonResponse(SW_VISITOR_DATA_RESPONSE)
                    request.url.encodedPath.endsWith("account_menu") ->
                        jsonResponse(ACCOUNT_MENU_JSON)
                    request.url.encodedPath.endsWith("browse") ->
                        jsonResponse(LIBRARY_PLAYLISTS_JSON)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            },
        ) { repo, sessionStore, playlistDao ->
            val playlists = repo.syncUserPlaylists()

            assertEquals(listOf("LM", "PLmorning"), playlists.map { it.playlistId })
            assertEquals("Mañanas Chill", playlists[1].title)
            assertEquals(42, playlists[1].trackCount)
            assertEquals(fixedClock.millis(), playlists[1].lastSyncedEpochMs)
            assertEquals("Samuel", sessionStore.load()?.profile?.name)
            assertEquals("samuel@example.com", sessionStore.load()?.profile?.email)
            assertEquals(2, playlistDao.getAll().size)
        }
    }

    @Test
    fun getPlaylistTracks_readsTracksAndUpdatesCachedTrackCount() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { request ->
                when {
                    request.url.encodedPath.endsWith("sw.js_data") ->
                        jsonResponse(SW_VISITOR_DATA_RESPONSE)
                    request.url.encodedPath.endsWith("browse") ->
                        jsonResponse(PLAYLIST_PAGE_JSON)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            },
        ) { repo, _, playlistDao ->
            playlistDao.replaceAll(
                listOf(CachedPlaylistEntity("PLmorning", "Mañanas Chill", 0, null, 0L)),
            )

            val tracks = repo.getPlaylistTracks("PLmorning")

            assertEquals(1, tracks.size)
            assertEquals("dQw4w9WgXcQ", tracks.first().videoId)
            assertEquals("Sunrise Song", tracks.first().title)
            assertEquals("Morning Artist", tracks.first().artist)
            assertEquals(213, tracks.first().durationSeconds)
            assertEquals(1, playlistDao.getById("PLmorning")?.trackCount)
        }
    }

    @Test
    fun getPlaylistTracks_whenPlaylistHasNoTracks_throwsEmptyPlaylist() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { request ->
                when {
                    request.url.encodedPath.endsWith("sw.js_data") ->
                        jsonResponse(SW_VISITOR_DATA_RESPONSE)
                    request.url.encodedPath.endsWith("browse") ->
                        jsonResponse(EMPTY_PLAYLIST_PAGE_JSON)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            },
        ) { repo, _, _ ->
            val error = runCatching { repo.getPlaylistTracks("PLempty") }.exceptionOrNull()

            assertTrue(error is MusicSourceError.EmptyPlaylist)
        }
    }

    @Test
    fun resolveAudioStream_rejectsInvalidVideoId() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { jsonResponse("{}") },
        ) { repo, _, _ ->
            val error = runCatching { repo.resolveAudioStream("short") }.exceptionOrNull()

            assertEquals(
                MusicSourceError.Reason.INVALID_VIDEO_ID,
                (error as MusicSourceError.ExtractionFailed).reason,
            )
        }
    }

    @Test
    fun resolveAudioStream_returnsRedactedAudioStreamWithExoPlayerCapabilities() = runTest {
        var capturedHints: ContentHints? = null
        val signedUrl = "https://rr1.googlevideo.com/videoplayback?sig=VERY_SECRET_SIG"
        val fakeExtractor = FakeStreamExtractor { videoId, hints ->
            capturedHints = hints
            ExtractedStream(
                videoId = videoId,
                audioUrl = signedUrl,
                headers = mapOf("User-Agent" to "TestUA", "Cookie" to "SECRET_COOKIE"),
                loudnessDb = -5.2,
                expiresAt = null,
                contentLengthBytes = 1024L,
                itag = 251,
                mimeType = "audio/webm",
                codecs = "opus",
                bitrate = 128_000,
                sampleRate = 48_000,
                clientName = "WEB_REMIX",
                profileId = "WEB_REMIX",
                requireBoundedRange = false,
                rangeChunkSizeBytes = 0L,
            )
        }

        withRepository(
            hasInternet = true,
            initialSession = validSession,
            extractor = fakeExtractor,
            handler = { jsonResponse("{}") },
        ) { repo, _, _ ->
            val stream = repo.resolveAudioStream("dQw4w9WgXcQ")

            assertEquals(signedUrl, stream.url)
            assertEquals("audio/webm", stream.mimeType)
            assertEquals("opus", stream.codecs)
            assertEquals(128_000, stream.bitrate)
            assertFalse(stream.toString().contains("VERY_SECRET_SIG"))
            assertFalse(stream.toString().contains("SECRET_COOKIE"))
            assertFalse(capturedHints!!.wantVideo)
            assertTrue(capturedHints!!.allowHls)
            assertFalse(capturedHints!!.allowSabr)
            assertFalse(capturedHints!!.allowBoundedRange)
        }
    }

    @Test
    fun resolveAudioStream_mapsStreamResolveException() = runTest {
        val failingExtractor = FakeStreamExtractor { _, _ ->
            throw StreamResolveException(StreamResolveException.Reason.AGE_RESTRICTED, "restricted")
        }

        withRepository(
            hasInternet = true,
            initialSession = validSession,
            extractor = failingExtractor,
            handler = { jsonResponse("{}") },
        ) { repo, _, _ ->
            val error = runCatching { repo.resolveAudioStream("dQw4w9WgXcQ") }.exceptionOrNull()

            assertEquals(
                MusicSourceError.Reason.AGE_RESTRICTED,
                (error as MusicSourceError.ExtractionFailed).reason,
            )
        }
    }

    @Test
    fun signOut_clearsSessionPlaylistsAndInnerTubeState() = runTest {
        withRepository(
            hasInternet = true,
            initialSession = validSession,
            handler = { jsonResponse("{}") },
        ) { repo, sessionStore, playlistDao ->
            playlistDao.replaceAll(
                listOf(CachedPlaylistEntity("PL1", "Morning", 5, null, 1L)),
            )

            repo.signOut()

            assertNull(sessionStore.load())
            assertTrue(playlistDao.getAll().isEmpty())
        }
    }

    private suspend fun TestScope.withRepository(
        hasInternet: Boolean,
        initialSession: YtmSession?,
        extractor: StreamExtractor = FakeStreamExtractor { _, _ -> null },
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
        block: suspend (YtmMusicSourceRepository, InMemorySessionStore, InMemoryPlaylistDao) -> Unit,
    ) {
        val httpClient = HttpClient(MockEngine { request -> handler(request) }) {
            install(HttpTimeout)
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        val innerTube = InnerTube(httpClient = httpClient, retryDelay = {})
        val sessionStore = InMemorySessionStore(initialSession)
        val playlistDao = InMemoryPlaylistDao()
        val networkMonitor = object : NetworkMonitor {
            override fun hasValidatedInternet(): Boolean = hasInternet
        }
        val repository = YtmMusicSourceRepository(
            innerTube = innerTube,
            streamExtractor = extractor,
            sessionStore = sessionStore,
            playlistDao = playlistDao,
            networkMonitor = networkMonitor,
            clock = fixedClock,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        try {
            block(repository, sessionStore, playlistDao)
        } finally {
            innerTube.close()
            httpClient.close()
        }
    }

    private fun MockRequestHandleScope.jsonResponse(body: String): HttpResponseData = respond(
        content = body,
        status = HttpStatusCode.OK,
        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

    private class FakeStreamExtractor(
        private val onExtract: suspend (String, ContentHints) -> ExtractedStream?,
    ) : StreamExtractor {
        override suspend fun prewarm() = Unit

        override suspend fun extract(
            videoId: String,
            hints: ContentHints,
            excludedClients: Set<String>,
            audioQuality: AudioQuality,
            clientPlaybackNonce: String,
        ): ExtractedStream? = onExtract(videoId, hints)
    }

    private class InMemorySessionStore(initial: YtmSession?) : SessionStore {
        private val state = MutableStateFlow(initial)

        override fun observe(): Flow<YtmSession?> = state.asStateFlow()

        override suspend fun load(): YtmSession? = state.value

        override suspend fun save(session: YtmSession) {
            state.value = session
        }

        override suspend fun updateProfile(profile: AccountProfile?) {
            state.value = state.value?.copy(profile = profile)
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private class InMemoryPlaylistDao : PlaylistDao {
        private val state = MutableStateFlow<List<CachedPlaylistEntity>>(emptyList())

        override fun observeAll(): Flow<List<CachedPlaylistEntity>> = state.asStateFlow()

        override suspend fun getAll(): List<CachedPlaylistEntity> = state.value

        override suspend fun getById(playlistId: String): CachedPlaylistEntity? =
            state.value.firstOrNull { it.playlistId == playlistId }

        override suspend fun upsertAll(playlists: List<CachedPlaylistEntity>) {
            val map = state.value.associateBy { it.playlistId }.toMutableMap()
            playlists.forEach { map[it.playlistId] = it }
            state.value = map.values.toList()
        }

        override suspend fun clearAll() {
            state.value = emptyList()
        }

        override suspend fun replaceAll(playlists: List<CachedPlaylistEntity>) {
            state.value = playlists
        }
    }

    private companion object {
        const val SW_VISITOR_DATA_RESPONSE =
            ")]}'\n[[null,null,[[[null,null,null,null,null,null,null,null,null,null,null,null,null,\"Cgt0ZXN0LXZpc2l0b3I%3D\"]]]]]"

        val ACCOUNT_MENU_JSON = """
            {
              "actions": [
                {
                  "openPopupAction": {
                    "popup": {
                      "multiPageMenuRenderer": {
                        "header": {
                          "activeAccountHeaderRenderer": {
                            "accountName": { "runs": [{ "text": "Samuel" }] },
                            "email": { "runs": [{ "text": "samuel@example.com" }] },
                            "accountPhoto": { "thumbnails": [{ "url": "https://example.com/avatar.jpg" }] }
                          }
                        }
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val LIBRARY_PLAYLISTS_JSON = """
            {
              "contents": {
                "gridRenderer": {
                  "items": [
                    {
                      "musicTwoRowItemRenderer": {
                        "title": { "runs": [{ "text": "Mañanas Chill" }] },
                        "subtitle": { "runs": [{ "text": "Playlist • 42 canciones" }] },
                        "navigationEndpoint": {
                          "browseEndpoint": {
                            "browseId": "VLPLmorning",
                            "browseEndpointContextSupportedConfigs": {
                              "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_PLAYLIST" }
                            }
                          }
                        },
                        "thumbnailRenderer": {
                          "musicThumbnailRenderer": {
                            "thumbnail": { "thumbnails": [{ "url": "https://example.com/pl.jpg" }] }
                          }
                        }
                      }
                    },
                    {
                      "musicTwoRowItemRenderer": {
                        "title": { "runs": [{ "text": "Episodes for Later" }] },
                        "subtitle": { "runs": [{ "text": "Auto playlist" }] },
                        "navigationEndpoint": {
                          "browseEndpoint": {
                            "browseId": "VLSE",
                            "browseEndpointContextSupportedConfigs": {
                              "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_PLAYLIST" }
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val PLAYLIST_PAGE_JSON = """
            {
              "header": {
                "musicDetailHeaderRenderer": {
                  "title": { "runs": [{ "text": "Mañanas Chill" }] }
                }
              },
              "contents": {
                "musicPlaylistShelfRenderer": {
                  "contents": [
                    {
                      "musicResponsiveListItemRenderer": {
                        "playlistItemData": { "videoId": "dQw4w9WgXcQ" },
                        "flexColumns": [
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": { "runs": [{ "text": "Sunrise Song" }] }
                            }
                          },
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": { "runs": [{ "text": "Morning Artist" }] }
                            }
                          }
                        ],
                        "fixedColumns": [
                          {
                            "musicResponsiveListItemFixedColumnRenderer": {
                              "text": { "runs": [{ "text": "3:33" }] }
                            }
                          }
                        ]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val EMPTY_PLAYLIST_PAGE_JSON = """
            {
              "header": {
                "musicDetailHeaderRenderer": {
                  "title": { "runs": [{ "text": "Empty" }] }
                }
              },
              "contents": {
                "musicPlaylistShelfRenderer": { "contents": [] }
              }
            }
        """.trimIndent()
    }
}
