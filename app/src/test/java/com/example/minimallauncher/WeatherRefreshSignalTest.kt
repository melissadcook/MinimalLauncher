package com.example.minimallauncher

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherRefreshSignalTest {

    @Test
    fun routineCheckAfterForcedRefreshDoesNotDropTheForce() = runBlocking {
        val signal = WeatherRefreshSignal()
        // Long-press refresh, then screen-on / resume fires before the loop consumes it.
        signal.request(force = true)
        signal.request(force = false)
        assertTrue(signal.awaitNext())
    }

    @Test
    fun forceFlagIsConsumedOnceAndRoutineChecksStayRoutine() = runBlocking {
        val signal = WeatherRefreshSignal()
        signal.request(force = true)
        assertTrue(signal.awaitNext())

        signal.request(force = false)
        signal.request(force = false)
        assertFalse(signal.awaitNext())
    }
}
