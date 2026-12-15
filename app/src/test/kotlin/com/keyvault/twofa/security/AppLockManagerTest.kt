@file:OptIn(ExperimentalCoroutinesApi::class)

package com.keyvault.twofa.security

import com.keyvault.twofa.domain.model.AutoLockTimeout
import com.keyvault.twofa.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppLockManagerTest {

    private class FakeSettings(initial: AutoLockTimeout) : SettingsRepository {
        override val autoLockTimeout = MutableStateFlow(initial)
        override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
            autoLockTimeout.value = timeout
        }
    }

    /** Clock = virtual time; scheduled locks run on the same scheduler. */
    private fun TestScope.manager(timeout: AutoLockTimeout): AppLockManager =
        AppLockManager(FakeSettings(timeout), ElapsedClock { testScheduler.currentTime }, backgroundScope)
            .also { runCurrent() } // load the preference

    @Test
    fun `starts locked`() = runTest {
        assertEquals(AppLockState.Locked, manager(AutoLockTimeout.MINUTE_1).state.value)
    }

    @Test
    fun `immediately locks as soon as the app is backgrounded`() = runTest {
        val m = manager(AutoLockTimeout.IMMEDIATELY)
        m.unlock()
        m.onAppBackgrounded()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `short trip below the timeout keeps the vault unlocked`() = runTest {
        val m = manager(AutoLockTimeout.MINUTE_1)
        m.unlock()
        m.onAppBackgrounded()
        advanceTimeBy(59_000)
        m.onAppForegrounded()
        assertEquals(AppLockState.Unlocked, m.state.value)
        advanceTimeBy(120_000)
        assertEquals(AppLockState.Unlocked, m.state.value) // scheduled lock was cancelled on return
    }

    @Test
    fun `scheduled lock fires while still in the background`() = runTest {
        val m = manager(AutoLockTimeout.SECONDS_30)
        m.unlock()
        m.onAppBackgrounded()
        advanceTimeBy(29_999)
        assertEquals(AppLockState.Unlocked, m.state.value)
        advanceTimeBy(2)
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `foreground check locks even if the scheduled job never ran (frozen process)`() = runTest {
        val clock = MutableClock()
        val m = AppLockManager(FakeSettings(AutoLockTimeout.MINUTE_1), clock, backgroundScope).also { runCurrent() }
        m.unlock()
        m.onAppBackgrounded()
        clock.now += 61_000 // wall time passes, virtual scheduler does not
        m.onAppForegrounded()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `uses the pessimistic default until the preference has loaded`() = runTest {
        val m = AppLockManager(
            FakeSettings(AutoLockTimeout.MINUTES_15),
            ElapsedClock { testScheduler.currentTime },
            backgroundScope,
        ) // no runCurrent(): preference not collected yet
        m.unlock()
        m.onAppBackgrounded()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `changing the timeout applies to the next background trip`() = runTest {
        val settings = FakeSettings(AutoLockTimeout.MINUTES_5)
        val m = AppLockManager(settings, ElapsedClock { testScheduler.currentTime }, backgroundScope).also { runCurrent() }
        settings.setAutoLockTimeout(AutoLockTimeout.IMMEDIATELY)
        runCurrent()
        m.unlock()
        m.onAppBackgrounded()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `suppressed trip to the file picker does not lock with Immediately`() = runTest {
        val m = manager(AutoLockTimeout.IMMEDIATELY)
        m.unlock()
        m.suppressNextLock()
        advanceTimeBy(500)
        m.onAppBackgrounded()
        advanceTimeBy(20_000)
        m.onAppForegrounded()
        assertEquals(AppLockState.Unlocked, m.state.value)

        m.onAppBackgrounded() // suppression is single use
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `suppression is bounded in time`() = runTest {
        val m = manager(AutoLockTimeout.IMMEDIATELY)
        m.unlock()
        m.suppressNextLock()
        m.onAppBackgrounded()
        advanceTimeBy(AppLockManager.SUPPRESSED_MAX_AWAY_MILLIS + 1)
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `suppression expires if the trip does not start promptly`() = runTest {
        val m = manager(AutoLockTimeout.IMMEDIATELY)
        m.unlock()
        m.suppressNextLock()
        advanceTimeBy(AppLockManager.SUPPRESS_START_WINDOW_MILLIS + 1)
        m.onAppBackgrounded()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    @Test
    fun `backgrounding while locked records nothing`() = runTest {
        val m = manager(AutoLockTimeout.MINUTE_1)
        m.onAppBackgrounded()
        m.onAppForegrounded()
        m.unlock()
        m.onAppForegrounded()
        assertEquals(AppLockState.Unlocked, m.state.value)
    }

    @Test
    fun `manual lock`() = runTest {
        val m = manager(AutoLockTimeout.MINUTE_1)
        m.unlock()
        m.lock()
        assertEquals(AppLockState.Locked, m.state.value)
    }

    private class MutableClock(var now: Long = 0) : ElapsedClock {
        override fun elapsedMillis() = now
    }
}
