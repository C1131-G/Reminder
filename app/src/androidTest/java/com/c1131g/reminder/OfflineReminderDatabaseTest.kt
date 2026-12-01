package com.c1131g.reminder

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineReminderDatabaseTest {
    @Test
    fun pendingReminderAndHistorySurviveDatabaseReopen() {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "offline-reminder-${UUID.randomUUID()}.db"
        val owner = UUID.randomUUID().toString()
        val item = ReminderItem(UUID.randomUUID().toString(), owner, "Call friend", ReminderKind.FRIEND,
            "Discuss the trip", listOf("friends"), LocalDate.now().plusDays(1), LocalTime.of(8, 0), RepeatRule.ONCE)
        try {
            Room.databaseBuilder(context, ReminderDatabase::class.java, name).build().also { db ->
                db.dao().upsert(item.toEntity("2026-12-01T10:00:00Z"))
                db.dao().upsertOccurrence(OccurrenceEntity(UUID.randomUUID().toString(), owner, item.id,
                    item.startDate.atTime(item.time).toString(), "SNOOZED", "2026-12-01T10:01:00Z"))
                db.close()
            }
            Room.databaseBuilder(context, ReminderDatabase::class.java, name).build().also { db ->
                assertEquals(item, db.dao().all(owner).single().toItem())
                assertTrue(db.dao().pending(owner).single().pending)
                assertEquals("SNOOZED", db.dao().allOccurrences(owner).single().action)
                assertTrue(db.dao().pendingOccurrences(owner).single().pending)
                db.close()
            }
        } finally {
            assertTrue(context.deleteDatabase(name))
        }
      }
    }
}
