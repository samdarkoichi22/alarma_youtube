package com.ytmalarm.app

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class BootstrapUnitTest {
    @Test
    fun phase0_sanityCheck() = runTest {
        assertEquals("YTMAlarm", "YTMAlarm")
    }
}
