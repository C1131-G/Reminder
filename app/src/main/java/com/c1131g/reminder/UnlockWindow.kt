package com.c1131g.reminder

private const val UNLOCK_LASTS_MS = 72 * 60 * 60_000L

/** The fingerprint is asked once every 72 hours. In between, the app opens without a lock. */
fun unlockDue(
    unlockedAt: Long,
    now: Long = System.currentTimeMillis(),
): Boolean = now - unlockedAt !in 0 until UNLOCK_LASTS_MS
