package com.liaocl.unlockphone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastKeepAlivePolicyTest {

    @Test
    fun `wake lock coordinator acquires once and releases idempotently`() {
        var acquires = 0
        var releases = 0
        val coordinator = BroadcastWakeLockCoordinator(
            acquire = { acquires++ },
            release = { releases++ },
        )

        assertFalse(coordinator.isHeld)
        coordinator.sync(false)
        assertEquals(0, acquires)
        assertEquals(0, releases)

        coordinator.sync(true)
        assertTrue(coordinator.isHeld)
        assertEquals(1, acquires)
        assertEquals(0, releases)

        coordinator.sync(true)
        assertEquals(1, acquires)
        assertEquals(0, releases)

        coordinator.sync(false)
        assertFalse(coordinator.isHeld)
        assertEquals(1, acquires)
        assertEquals(1, releases)

        coordinator.sync(false)
        assertEquals(1, releases)
    }

    @Test
    fun `failed acquire keeps coordinator unheld so next sync retries`() {
        var acquires = 0
        var releases = 0
        val coordinator = BroadcastWakeLockCoordinator(
            acquire = {
                acquires++
                if (acquires == 1) throw IllegalStateException("denied")
                // second attempt succeeds
            },
            release = { releases++ },
        )

        try {
            coordinator.sync(true)
            throw AssertionError("expected first acquire to throw")
        } catch (expected: IllegalStateException) {
            // expected
        }
        assertFalse(coordinator.isHeld)
        assertEquals(1, acquires)
        assertEquals(0, releases)

        coordinator.sync(true)
        assertTrue(coordinator.isHeld)
        assertEquals(2, acquires)

        coordinator.sync(false)
        assertFalse(coordinator.isHeld)
        assertEquals(1, releases)
    }
}
