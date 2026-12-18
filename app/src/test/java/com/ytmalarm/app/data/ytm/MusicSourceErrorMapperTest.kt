package com.ytmalarm.app.data.ytm

import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.extraction.StreamResolveException
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MusicSourceErrorMapperTest {

    @Test
    fun http401And403_mapToSessionExpired() {
        listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden).forEach { status ->
            val mapped = InnerTubeHttpException("browse", status).toMusicSourceError()

            assertTrue("status ${status.value}", mapped is MusicSourceError.SessionExpired)
        }
    }

    @Test
    fun otherHttpStatuses_mapToExtractionFailedHttpError() {
        val mapped = InnerTubeHttpException("browse", HttpStatusCode.InternalServerError).toMusicSourceError()

        assertEquals(MusicSourceError.Reason.HTTP_ERROR, (mapped as MusicSourceError.ExtractionFailed).reason)
    }

    @Test
    fun ioFailures_mapToNoNetwork() {
        listOf(UnknownHostException("host"), SocketTimeoutException("slow"), IOException("reset")).forEach {
            assertTrue(it::class.simpleName, it.toMusicSourceError() is MusicSourceError.NoNetwork)
        }
    }

    @Test
    fun wrappedIoFailure_isFoundThroughCauseChain() {
        val wrapped = IllegalStateException("wrapper", UnknownHostException("host"))

        assertTrue(wrapped.toMusicSourceError() is MusicSourceError.NoNetwork)
    }

    @Test
    fun streamResolveReasons_areTranslated() {
        assertTrue(resolve(StreamResolveException.Reason.NETWORK) is MusicSourceError.NoNetwork)
        assertReason(MusicSourceError.Reason.UNAVAILABLE, resolve(StreamResolveException.Reason.UNAVAILABLE))
        assertReason(MusicSourceError.Reason.AGE_RESTRICTED, resolve(StreamResolveException.Reason.AGE_RESTRICTED))
        assertReason(MusicSourceError.Reason.NO_PLAYABLE_STREAM, resolve(StreamResolveException.Reason.NO_PLAYABLE_STREAM))
        assertReason(MusicSourceError.Reason.NO_PLAYABLE_STREAM, resolve(StreamResolveException.Reason.NO_MUSIC_VIDEO))
        assertReason(MusicSourceError.Reason.UNKNOWN, resolve(StreamResolveException.Reason.UNKNOWN))
    }

    @Test
    fun serializationFailure_mapsToPlaylistUnreadable() {
        assertReason(
            MusicSourceError.Reason.PLAYLIST_UNREADABLE,
            SerializationException("bad json").toMusicSourceError(),
        )
    }

    @Test
    fun unknownException_mapsToExtractionFailedUnknown() {
        assertReason(MusicSourceError.Reason.UNKNOWN, IllegalStateException("boom").toMusicSourceError())
    }

    @Test
    fun existingMusicSourceError_isReturnedAsIs() {
        val original = MusicSourceError.EmptyPlaylist()

        assertSame(original, original.toMusicSourceError())
    }

    @Test
    fun mappedErrors_neverCarryCauseOrOriginalMessage() {
        val leaky = IOException("https://rr1.googlevideo.com/videoplayback?sig=SECRET&cookie=SECRET")

        val mapped = leaky.toMusicSourceError()

        assertEquals(null, mapped.cause)
        assertTrue(!mapped.message.orEmpty().contains("SECRET"))
    }

    private fun resolve(reason: StreamResolveException.Reason): MusicSourceError =
        StreamResolveException(reason, "failed").toMusicSourceError()

    private fun assertReason(expected: MusicSourceError.Reason, actual: MusicSourceError) {
        assertEquals(expected, (actual as MusicSourceError.ExtractionFailed).reason)
    }
}
