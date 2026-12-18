package com.ytmalarm.app.service

import android.media.RingtoneManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FallbackToneSelectorTest {

    @Test
    fun selectOrderedCandidates_prioritizesAlarmNotificationRingtoneAndDeduplicates() {
        val resolved = FallbackToneSelector.selectOrderedCandidates(
            primaryResolver = { type ->
                when (type) {
                    RingtoneManager.TYPE_ALARM -> "uri://alarm"
                    RingtoneManager.TYPE_NOTIFICATION -> "uri://notification"
                    RingtoneManager.TYPE_RINGTONE -> "uri://ringtone"
                    else -> null
                }
            },
            backupCandidates = listOf("uri://alarm", "uri://backup"),
        )

        assertEquals(
            listOf("uri://alarm", "uri://notification", "uri://ringtone", "uri://backup"),
            resolved,
        )
    }

    @Test
    fun selectOrderedCandidates_fallsBackWhenAlarmUriIsNull() {
        val resolved = FallbackToneSelector.selectOrderedCandidates(
            primaryResolver = { type ->
                when (type) {
                    RingtoneManager.TYPE_ALARM -> null
                    RingtoneManager.TYPE_NOTIFICATION -> "uri://notification"
                    RingtoneManager.TYPE_RINGTONE -> "uri://ringtone"
                    else -> null
                }
            },
        )

        assertEquals(listOf("uri://notification", "uri://ringtone"), resolved)
    }

    @Test
    fun selectOrderedCandidates_fallsBackToRingtoneWhenAlarmAndNotificationAreNull() {
        val resolved = FallbackToneSelector.selectOrderedCandidates(
            primaryResolver = { type ->
                if (type == RingtoneManager.TYPE_RINGTONE) "uri://ringtone" else null
            },
        )

        assertEquals(listOf("uri://ringtone"), resolved)
    }

    @Test
    fun selectOrderedCandidates_survivesResolverExceptions() {
        val resolved = FallbackToneSelector.selectOrderedCandidates(
            primaryResolver = { type ->
                when (type) {
                    RingtoneManager.TYPE_ALARM -> error("OEM ringtone query failed")
                    RingtoneManager.TYPE_NOTIFICATION -> "uri://notification"
                    else -> null
                }
            },
        )

        assertEquals(listOf("uri://notification"), resolved)
    }

    @Test
    fun startFirstPlayable_fallsBackWhenFirstCandidateThrows() {
        val attempted = mutableListOf<String>()

        val result = FallbackToneSelector.startFirstPlayable(
            candidates = listOf("uri://alarm", "uri://notification", "uri://ringtone"),
            starter = { candidate ->
                attempted.add(candidate)
                if (candidate == "uri://alarm") {
                    throw IllegalStateException("Corrupt alarm tone")
                }
                "playing:$candidate"
            },
        )

        assertEquals("playing:uri://notification", result)
        assertEquals(listOf("uri://alarm", "uri://notification"), attempted)
    }

    @Test
    fun startFirstPlayable_returnsNullWithoutThrowingWhenAllCandidatesFail() {
        val failures = mutableListOf<String>()

        val result = FallbackToneSelector.startFirstPlayable(
            candidates = listOf("uri://alarm", "uri://notification"),
            starter = { throw RuntimeException("No audio hardware") },
            onCandidateFailure = { candidate, _ -> failures.add(candidate) },
        )

        assertNull(result)
        assertEquals(listOf("uri://alarm", "uri://notification"), failures)
    }
}
