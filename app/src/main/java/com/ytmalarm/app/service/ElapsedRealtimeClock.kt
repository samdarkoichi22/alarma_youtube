package com.ytmalarm.app.service

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Monotonic elapsed-realtime clock abstraction so duration countdowns and fade-outs
 * remain immune to system wall-clock changes and are deterministically testable.
 */
fun interface ElapsedRealtimeClock {
    fun elapsedRealtimeMillis(): Long
}

@Singleton
class SystemElapsedRealtimeClock @Inject constructor() : ElapsedRealtimeClock {
    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
}
