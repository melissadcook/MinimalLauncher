package com.example.minimallauncher

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel

/**
 * Coalesces weather refresh requests without losing a forced refresh.
 *
 * Wake-ups are conflated (many requests while a fetch is in flight become one follow-up check),
 * but the "force" bit is sticky: a routine check that arrives after a forced one can never
 * downgrade it.
 */
internal class WeatherRefreshSignal {
    private val wakeups = Channel<Unit>(Channel.CONFLATED)
    private val forcePending = AtomicBoolean(false)

    fun request(force: Boolean) {
        if (force) forcePending.set(true)
        wakeups.trySend(Unit)
    }

    /** Suspends until a request arrives. Returns true if any request since the last call was forced. */
    suspend fun awaitNext(): Boolean {
        wakeups.receive()
        return forcePending.getAndSet(false)
    }
}
