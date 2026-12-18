package com.ytmalarm.app.data.ytm

import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.extraction.StreamResolveException
import kotlinx.serialization.SerializationException
import java.io.IOException

/**
 * Errores limpios de la fuente de música. Nunca llevan `cause` ni datos de la petición original:
 * las excepciones de red/HTTP pueden contener URLs firmadas o cabeceras de autenticación.
 */
sealed class MusicSourceError(message: String) : Exception(message) {

    /** Falta la sesión, las cookies expiraron o YouTube respondió 401/403. */
    class SessionExpired : MusicSourceError("La sesión de YouTube Music falta o expiró")

    /** Sin conectividad o fallo de transporte (DNS, timeout, conexión rechazada). */
    class NoNetwork : MusicSourceError("Sin conexión a internet")

    /** La playlist existe pero no tiene pistas reproducibles. */
    class EmptyPlaylist : MusicSourceError("La playlist no tiene pistas")

    /** Falló la lectura de YouTube Music o la extracción del stream de audio. */
    class ExtractionFailed(val reason: Reason = Reason.UNKNOWN) :
        MusicSourceError("No se pudo obtener el contenido de YouTube Music (${reason.name})")

    enum class Reason {
        UNAVAILABLE,
        AGE_RESTRICTED,
        NO_PLAYABLE_STREAM,
        PLAYLIST_UNREADABLE,
        INVALID_VIDEO_ID,
        HTTP_ERROR,
        UNKNOWN,
    }
}

private const val MAX_CAUSE_DEPTH = 8

/** Traduce cualquier excepción del cliente InnerTubeX / red a un [MusicSourceError] sin filtrar detalles. */
internal fun Throwable.toMusicSourceError(): MusicSourceError {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth < MAX_CAUSE_DEPTH) {
        when (current) {
            is MusicSourceError -> return current
            is InnerTubeHttpException -> return httpStatusToError(current.status.value)
            is StreamResolveException -> return current.reason.toError()
            is IOException -> return MusicSourceError.NoNetwork()
            is SerializationException -> return MusicSourceError.ExtractionFailed(MusicSourceError.Reason.PLAYLIST_UNREADABLE)
        }
        current = current.cause?.takeIf { it !== current }
        depth++
    }
    return MusicSourceError.ExtractionFailed(MusicSourceError.Reason.UNKNOWN)
}

internal fun httpStatusToError(status: Int): MusicSourceError = when (status) {
    401, 403 -> MusicSourceError.SessionExpired()
    else -> MusicSourceError.ExtractionFailed(MusicSourceError.Reason.HTTP_ERROR)
}

private fun StreamResolveException.Reason.toError(): MusicSourceError = when (this) {
    StreamResolveException.Reason.NETWORK -> MusicSourceError.NoNetwork()
    StreamResolveException.Reason.UNAVAILABLE -> MusicSourceError.ExtractionFailed(MusicSourceError.Reason.UNAVAILABLE)
    StreamResolveException.Reason.AGE_RESTRICTED -> MusicSourceError.ExtractionFailed(MusicSourceError.Reason.AGE_RESTRICTED)
    StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    StreamResolveException.Reason.EXPLICIT_UNSUPPORTED,
    StreamResolveException.Reason.NO_MUSIC_VIDEO,
    -> MusicSourceError.ExtractionFailed(MusicSourceError.Reason.NO_PLAYABLE_STREAM)
    StreamResolveException.Reason.UNKNOWN -> MusicSourceError.ExtractionFailed(MusicSourceError.Reason.UNKNOWN)
}
