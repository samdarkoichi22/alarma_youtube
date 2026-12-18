package com.ytmalarm.app.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmAutoStopRunnerTest {

    @Test
    fun oneMinuteDuration_countsDownAndRunsTwoSecondFadeOut() = runTest {
        val runner = AlarmAutoStopRunner(ElapsedRealtimeClock { testScheduler.currentTime })
        val remainingHistory = mutableListOf<Long>()
        val volumeHistory = mutableListOf<Float>()
        var fadeStartElapsed: Long? = null

        runner.runCountdownAndFadeOut(
            durationMinutes = 1,
            onRemainingChanged = { remainingHistory.add(it) },
            onFadeOutStarted = { fadeStartElapsed = testScheduler.currentTime },
            onVolumeChanged = { volumeHistory.add(it) },
        )

        assertEquals(60_000L, remainingHistory.first())
        assertEquals(0L, remainingHistory.last())
        assertEquals(60_000L, fadeStartElapsed)
        assertEquals(62_000L, testScheduler.currentTime)
        assertEquals(1.0f, volumeHistory.first(), 0.001f)
        assertEquals(0.0f, volumeHistory.last(), 0.001f)
        assertTrue(volumeHistory.size > 10)
        // Volume must be monotonically non-increasing during fade-out.
        for (i in 1 until volumeHistory.size) {
            assertTrue(volumeHistory[i] <= volumeHistory[i - 1])
        }
    }

    @Test
    fun fiveMinuteDefaultDuration_startsFadeOutAtExactElapsedDeadline() = runTest {
        val runner = AlarmAutoStopRunner(ElapsedRealtimeClock { testScheduler.currentTime })
        var fadeStartElapsed: Long? = null

        runner.runCountdownAndFadeOut(
            durationMinutes = 5,
            onRemainingChanged = {},
            onFadeOutStarted = { fadeStartElapsed = testScheduler.currentTime },
            onVolumeChanged = {},
        )

        assertEquals(300_000L, fadeStartElapsed)
        assertEquals(302_000L, testScheduler.currentTime)
    }

    @Test
    fun clampsOutOfRangeDurationsToValidBounds() = runTest {
        val runner = AlarmAutoStopRunner(ElapsedRealtimeClock { testScheduler.currentTime })
        var minFadeStart: Long? = null

        runner.runCountdownAndFadeOut(
            durationMinutes = 0,
            onRemainingChanged = {},
            onFadeOutStarted = { minFadeStart = testScheduler.currentTime },
            onVolumeChanged = {},
        )

        assertEquals(60_000L, minFadeStart)

        val secondStart = testScheduler.currentTime
        var maxFadeStart: Long? = null
        runner.runCountdownAndFadeOut(
            durationMinutes = 500,
            onRemainingChanged = {},
            onFadeOutStarted = { maxFadeStart = testScheduler.currentTime - secondStart },
            onVolumeChanged = {},
        )

        assertEquals(120 * 60_000L, maxFadeStart)
    }

    @Test
    fun cancellingMidCountdown_stopsImmediatelyWithoutTriggeringFadeOut() = runTest {
        val runner = AlarmAutoStopRunner(ElapsedRealtimeClock { testScheduler.currentTime })
        var fadeStarted = false
        val volumes = mutableListOf<Float>()
        var lastRemaining = -1L

        val job = launch {
            runner.runCountdownAndFadeOut(
                durationMinutes = 2,
                onRemainingChanged = { lastRemaining = it },
                onFadeOutStarted = { fadeStarted = true },
                onVolumeChanged = { volumes.add(it) },
            )
        }

        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(105_000L, lastRemaining)

        job.cancel()
        advanceTimeBy(120_000L)
        runCurrent()

        assertFalse(fadeStarted)
        assertTrue(volumes.isEmpty())
    }

    @Test
    fun cancellingMidFadeOut_stopsFurtherVolumeSteps() = runTest {
        val runner = AlarmAutoStopRunner(ElapsedRealtimeClock { testScheduler.currentTime })
        val volumes = mutableListOf<Float>()

        val job = launch {
            runner.runCountdownAndFadeOut(
                durationMinutes = 1,
                onRemainingChanged = {},
                onFadeOutStarted = {},
                onVolumeChanged = { volumes.add(it) },
            )
        }

        // Advance into the middle of the 2-second fade-out (60s + 1s).
        advanceTimeBy(61_000L)
        runCurrent()
        assertTrue(volumes.isNotEmpty())
        assertTrue(volumes.last() > 0f)

        val countAtCancel = volumes.size
        job.cancel()
        advanceTimeBy(5_000L)
        runCurrent()

        assertEquals(countAtCancel, volumes.size)
    }
}
