package com.ytmalarm.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPlaybackStateHolderTest {

    @Test
    fun startsIdleAndTransitionsThroughActiveAndFadeOutBackToIdle() {
        val holder = AlarmPlaybackStateHolder()
        assertEquals(AlarmRingingState.Idle, holder.state.value)

        val sessionId = holder.startSession(
            alarmId = 10L,
            label = "Gym",
            durationMinutes = 5,
            isFallbackMode = true,
        )

        val started = holder.state.value as AlarmRingingState.Active
        assertEquals(sessionId, started.sessionId)
        assertEquals(10L, started.alarmId)
        assertEquals("Gym", started.label)
        assertEquals(300_000L, started.totalDurationMillis)
        assertEquals(300_000L, started.remainingMillis)
        assertEquals(1.0f, started.progress, 0.001f)
        assertFalse(started.isFadingOut)

        holder.updateRemaining(sessionId, 150_000L)
        val halfway = holder.state.value as AlarmRingingState.Active
        assertEquals(0.5f, halfway.progress, 0.001f)

        holder.markFadingOut(sessionId)
        val fading = holder.state.value as AlarmRingingState.Active
        assertTrue(fading.isFadingOut)
        assertEquals(0L, fading.remainingMillis)
        assertEquals(0.0f, fading.progress, 0.001f)

        holder.clearSession(sessionId)
        assertEquals(AlarmRingingState.Idle, holder.state.value)
    }

    @Test
    fun staleSessionUpdatesAndClearsDoNotAffectNewerSession() {
        val holder = AlarmPlaybackStateHolder()
        val firstSession = holder.startSession(
            alarmId = 1L,
            label = "First",
            durationMinutes = 5,
            isFallbackMode = true,
        )
        val secondSession = holder.startSession(
            alarmId = 2L,
            label = "Second",
            durationMinutes = 10,
            isFallbackMode = true,
        )

        holder.updateAlarmMetadata(firstSession, label = "Stale", durationMinutes = 1)
        holder.updateRemaining(firstSession, 1_000L)
        holder.markFadingOut(firstSession)
        holder.clearSession(firstSession)

        val current = holder.state.value as AlarmRingingState.Active
        assertEquals(secondSession, current.sessionId)
        assertEquals(2L, current.alarmId)
        assertEquals("Second", current.label)
        assertEquals(600_000L, current.remainingMillis)
        assertFalse(current.isFadingOut)
    }
}
