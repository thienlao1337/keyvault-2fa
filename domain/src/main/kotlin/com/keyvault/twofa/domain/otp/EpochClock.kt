package com.keyvault.twofa.domain.otp

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Wall-clock source in Unix epoch milliseconds. Injected so tests can control time. */
fun interface EpochClock {
    fun nowMillis(): Long

    companion object {
        val Default: EpochClock = EpochClock { System.currentTimeMillis() }
    }
}

/**
 * Emits the current time immediately, then once at every whole-second boundary.
 * Aligning to the second keeps the countdown in step with the system clock instead of drifting.
 */
fun EpochClock.secondTicks(): Flow<Long> = flow {
    while (true) {
        val now = nowMillis()
        emit(now)
        delay(1_000L - Math.floorMod(now, 1_000L))
    }
}
