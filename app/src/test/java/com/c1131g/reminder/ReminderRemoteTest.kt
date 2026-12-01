package com.c1131g.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderRemoteTest {
    @Test fun remoteRoundTripPreservesScheduleAndTags() {
        val item = ReminderItem(
            "123e4567-e89b-12d3-a456-426614174000", "123e4567-e89b-12d3-a456-426614174001",
            "Watch a film", ReminderKind.WATCH, "With a friend", listOf("weekend", "favourite"),
            LocalDate.of(2027, 1, 2), LocalTime.of(19, 30), RepeatRule.WEEKDAYS, 96,
        )
        val restored = item.toEntity("2026-12-01T12:00:00Z").toRemote().toLocal().toItem()
        assertEquals(item, restored)
    }

    @Test fun newerTimestampWinsIncludingDeletion() {
        assertTrue(newerVersion("2026-12-01T12:00:01Z", "2026-12-01T12:00:00Z"))
        assertFalse(newerVersion("2026-12-01T12:00:00Z", "2026-12-01T12:00:01Z"))
    }
}
