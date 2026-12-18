package com.ytmalarm.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPlaybackStateHolderTest {

    @Test
    fun startsIdleAndTransitionsThroughPlaylistModeAndFadeOutBackToIdle() {
        val holder = AlarmPlaybackStateHolder()
        assertEquals(RingingUiState.Idle, holder.state.value)

        val sessionId = holder.startSession(
            alarmId = 10L,
            label = "Gym",
            durationMinutes = 5,
            playbackMode = RingingPlaybackMode.LoadingPlaylist,
            playlistTitle = "Mañanas Chill",
        )

        val started = holder.state.value as RingingUiState.Active
        assertEquals(sessionId, started.sessionId)
        assertEquals(10L, started.alarmId)
        assertEquals("Gym", started.label)
        assertEquals("Mañanas Chill", started.playlistTitle)
        assertEquals(300_000L, started.totalDurationMillis)
        assertEquals(300_000L, started.remainingMillis)
        assertEquals(1.0f, started.progress, 0.001f)
        assertFalse(started.isFallbackMode)
        assertFalse(started.isPlayingPlaylist)
        assertFalse(started.canSkipNext)
        assertFalse(started.isFadingOut)

        holder.updatePlaybackMode(
            sessionId = sessionId,
            playbackMode = RingingPlaybackMode.PlayingPlaylist(
                trackTitle = "Sunrise Song",
                trackArtist = "Morning Artist",
                trackArtworkUrl = "https://example.com/art.jpg",
                canSkipNext = true,
            ),
        )

        val playing = holder.state.value as RingingUiState.Active
        assertTrue(playing.isPlayingPlaylist)
        assertFalse(playing.isFallbackMode)
        assertTrue(playing.canSkipNext)
        assertEquals("Sunrise Song", playing.trackTitle)
        assertEquals("Morning Artist", playing.trackArtist)
        assertEquals("https://example.com/art.jpg", playing.trackArtworkUrl)

        holder.updatePlaybackMode(
            sessionId = sessionId,
            playbackMode = RingingPlaybackMode.PlayingPlaylist(
                trackTitle = "Sunrise Song",
                trackArtist = "Morning Artist",
                trackArtworkUrl = "https://example.com/art.jpg",
                canSkipNext = true,
                isSwitchingTrack = true,
            ),
        )
        assertFalse((holder.state.value as RingingUiState.Active).canSkipNext)

        holder.updatePlaybackMode(
            sessionId = sessionId,
            playbackMode = RingingPlaybackMode.PlayingPlaylist(
                trackTitle = "Second Song",
                trackArtist = "Artist 2",
                trackArtworkUrl = null,
                canSkipNext = true,
            ),
        )
        holder.updateRemaining(sessionId, 150_000L)
        val halfway = holder.state.value as RingingUiState.Active
        assertEquals(0.5f, halfway.progress, 0.001f)
        assertTrue(halfway.canSkipNext)

        holder.markFadingOut(sessionId)
        val fading = holder.state.value as RingingUiState.Active
        assertTrue(fading.isFadingOut)
        assertFalse(fading.canSkipNext)
        assertEquals(0L, fading.remainingMillis)
        assertEquals(0.0f, fading.progress, 0.001f)

        holder.clearSession(sessionId)
        assertEquals(RingingUiState.Idle, holder.state.value)
    }

    @Test
    fun fallbackModeExposesFallbackFlagAndClearsTrackMetadata() {
        val holder = AlarmPlaybackStateHolder()
        val sessionId = holder.startSession(
            alarmId = 7L,
            label = "Universidad",
            durationMinutes = 3,
            playbackMode = RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK),
            playlistTitle = "Focus",
        )

        val active = holder.state.value as RingingUiState.Active
        assertTrue(active.isFallbackMode)
        assertFalse(active.isPlayingPlaylist)
        assertFalse(active.canSkipNext)
        assertNull(active.trackTitle)
        assertNull(active.trackArtist)
        assertNull(active.trackArtworkUrl)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK),
            active.playbackMode,
        )

        holder.clearSession(sessionId)
        assertEquals(RingingUiState.Idle, holder.state.value)
    }

    @Test
    fun staleSessionUpdatesAndClearsDoNotAffectNewerSession() {
        val holder = AlarmPlaybackStateHolder()
        val firstSession = holder.startSession(
            alarmId = 1L,
            label = "First",
            durationMinutes = 5,
            playbackMode = RingingPlaybackMode.Fallback(FallbackReason.SYSTEM_TONE_CONFIGURED),
        )
        val secondSession = holder.startSession(
            alarmId = 2L,
            label = "Second",
            durationMinutes = 10,
            playbackMode = RingingPlaybackMode.LoadingPlaylist,
        )

        holder.updateAlarmMetadata(firstSession, label = "Stale", durationMinutes = 1)
        holder.updatePlaybackMode(
            firstSession,
            RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK),
        )
        holder.updateRemaining(firstSession, 1_000L)
        holder.markFadingOut(firstSession)
        holder.clearSession(firstSession)

        val current = holder.state.value as RingingUiState.Active
        assertEquals(secondSession, current.sessionId)
        assertEquals(2L, current.alarmId)
        assertEquals("Second", current.label)
        assertEquals(600_000L, current.remainingMillis)
        assertEquals(RingingPlaybackMode.LoadingPlaylist, current.playbackMode)
        assertFalse(current.isFadingOut)
    }
}
