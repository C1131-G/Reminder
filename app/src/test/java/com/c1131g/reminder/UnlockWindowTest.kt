package com.c1131g.reminder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockWindowTest {
    private val unlockedAt = 1_000_000_000_000L
    private val hour = 60 * 60_000L

    @Test
    fun staysOpenFor72Hours() {
        assertFalse(unlockDue(unlockedAt, unlockedAt))
        assertFalse(unlockDue(unlockedAt, unlockedAt + 72 * hour - 1))
        assertTrue(unlockDue(unlockedAt, unlockedAt + 72 * hour))
    }

    @Test
    fun asksWhenNeverUnlockedOrTheClockWentBack() {
        assertTrue(unlockDue(0L, unlockedAt))
        assertTrue(unlockDue(unlockedAt, unlockedAt - hour))
    }
}
