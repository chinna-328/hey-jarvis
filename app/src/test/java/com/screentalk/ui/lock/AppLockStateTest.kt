package com.screentalk.ui.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockStateTest {
    @Test
    fun lockedUntilUnlockedAndAgainAfterTheGracePeriod() {
        val s = AppLockState(graceMs = 60_000)
        assertFalse(s.locked(enabled = false))
        assertTrue(s.locked(enabled = true))
        s.unlock()
        assertFalse(s.locked(enabled = true))

        s.onBackground(nowMs = 1_000)
        s.onForeground(nowMs = 30_000) // quick switch to another app and back
        assertFalse(s.locked(enabled = true))

        s.onBackground(nowMs = 40_000)
        s.onForeground(nowMs = 200_000)
        assertTrue(s.locked(enabled = true))
    }
}
