package com.ytmalarm.app.data.ytm

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.security.AccountProfile
import kotlinx.coroutines.flow.Flow

/** Pista de una playlist de YouTube Music (metadatos públicos, sin URLs firmadas). */
data class MusicTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int? = null,
)

/**
 * Stream de audio directo listo para ExoPlayer.
 *
 * [url] está firmada y [headers] pueden incluir datos de sesión: ambos son sensibles, por lo que
 * `toString()` los redacta y jamás deben registrarse en Logcat.
 */
class AudioStream(
    val videoId: String,
    val url: String,
    val headers: Map<String, String>,
    val expiresAtEpochMs: Long?,
    val mimeType: String?,
    val codecs: String?,
    val bitrate: Int?,
    val loudnessDb: Double?,
) {
    override fun toString(): String =
        "AudioStream(videoId=$videoId, mimeType=$mimeType, codecs=$codecs, bitrate=$bitrate, url=<redacted>, headers=${headers.size})"
}

/**
 * Fuente de música (hoy YouTube Music vía InnerTubeX). Toda función `suspend` devuelve el
 * resultado directamente y lanza únicamente [MusicSourceError] (o `CancellationException`),
 * de modo que el resto de la app no conoce el cliente subyacente.
 */
interface MusicSourceRepository {

    /** Playlists en caché (Room); funciona sin conexión. */
    fun observeCachedPlaylists(): Flow<List<CachedPlaylistEntity>>

    /**
     * Descarga las playlists de la biblioteca de la cuenta y reemplaza la caché local.
     * También valida la sesión y refresca el perfil guardado.
     */
    suspend fun syncUserPlaylists(): List<CachedPlaylistEntity>

    /** Consulta nombre/avatar de la cuenta activa y los persiste junto a la sesión. */
    suspend fun refreshAccountProfile(): AccountProfile

    /** Devuelve hasta [maxTracks] pistas de la playlist; [MusicSourceError.EmptyPlaylist] si no hay ninguna. */
    suspend fun getPlaylistTracks(playlistId: String, maxTracks: Int = DEFAULT_MAX_TRACKS): List<MusicTrack>

    /** Resuelve la URL directa del mejor audio compatible con ExoPlayer (M4A/Opus). */
    suspend fun resolveAudioStream(videoId: String): AudioStream

    /** Borra sesión cifrada, caché de playlists y estado del cliente. */
    suspend fun signOut()

    companion object {
        const val DEFAULT_MAX_TRACKS = 300
    }
}
