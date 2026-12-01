package com.c1131g.reminder

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ReminderApplication::class)
class ReminderDataTest {
    private lateinit var context: Context
    private val firstOwner = UUID.randomUUID().toString()
    private val secondOwner = UUID.randomUUID().toString()

    @Before fun setUp() = runBlocking {
        context = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        ReminderData.showOwner(context, firstOwner)
    }

    @After fun tearDown() = runBlocking {
        ReminderData.showOwner(context, null)
    }

    private fun item(date: LocalDate = LocalDate.now().plusDays(1)) = ReminderItem(
        id = UUID.randomUUID().toString(), ownerId = firstOwner,
        title = "Call friend", kind = ReminderKind.FRIEND, note = "Ask about the trip",
        tags = listOf("friends"), startDate = date,
        time = LocalTime.of(8, 0), repeat = RepeatRule.ONCE,
    )

    @Test fun savedReminderRestoresForItsOwnerOnly() = runBlocking {
        val reminder = item()
        ReminderData.upsert(context, reminder)
        ReminderData.showOwner(context, null)
        ReminderData.showOwner(context, firstOwner)
        assertEquals(reminder, ReminderData.all(context, firstOwner).single())
        assertTrue(ReminderData.all(context, secondOwner).isEmpty())
    }

    @Test fun snoozeCanBeRestoredAndCompletionClearsOneTimeReminder() = runBlocking {
        val reminder = item(LocalDate.now().minusDays(1))
        ReminderData.upsert(context, reminder)
        assertEquals(reminder.id, ReminderData.all(context, firstOwner).single().id)
        ReminderData.snooze(context, firstOwner, reminder.id)
        val snoozed = ReminderData.all(context, firstOwner).single()
        assertNotNull(snoozed.snoozedUntilMillis)
        assertTrue(snoozed.alertAt()!!.isAfter(java.time.LocalDateTime.now()))
        ReminderData.complete(context, firstOwner, reminder.id)
        val completed = ReminderData.all(context, firstOwner).single()
        assertNull(completed.snoozedUntilMillis)
        assertNull(completed.nextDue())
        val history = ReminderDatabase.get(context).dao().allOccurrences(firstOwner)
        assertEquals(listOf("COMPLETED", "SNOOZED"), history.map { it.action }.sorted())
    }

    @Test fun deletingReminderRemovesItFromStorage() = runBlocking {
        val reminder = item()
        ReminderData.upsert(context, reminder)
        assertEquals(reminder.id, ReminderData.all(context, firstOwner).single().id)
        ReminderData.delete(context, firstOwner, reminder.id)
        assertTrue(ReminderData.all(context, firstOwner).isEmpty())
        assertNotNull(ReminderDatabase.get(context).dao().find(firstOwner, reminder.id)?.deletedAt)
    }

    @Test fun phaseTwoJsonIsImportedOnceIntoRoom() = runBlocking {
        val owner = UUID.randomUUID().toString()
        val reminder = item().copy(ownerId = owner)
        context.filesDir.resolve("reminders-$owner.json").writeText(
            """[{"id":"${reminder.id}","title":"Legacy reminder","kind":"CUSTOM","note":"Old note","tags":["old"],"date":"${reminder.startDate}","time":"08:00","repeat":"ONCE","weekdays":0,"completed":"","snoozed":0}]"""
        )
        ReminderData.showOwner(context, owner)
        assertEquals("Legacy reminder", ReminderData.all(context, owner).single().title)
        ReminderData.showOwner(context, null)
        ReminderData.showOwner(context, owner)
        assertEquals(1, ReminderData.all(context, owner).size)
        assertTrue(ReminderDatabase.get(context).dao().find(owner, reminder.id)?.pending == true)
    }

    @Test fun overdueReminderRecordsOneMissedOccurrence() = runBlocking {
        val reminder = item(LocalDate.now().minusDays(2))
        ReminderData.upsert(context, reminder)
        ReminderData.recordMissed(context, firstOwner)
        ReminderData.recordMissed(context, firstOwner)
        val missed = ReminderDatabase.get(context).dao().allOccurrences(firstOwner)
            .filter { it.reminderId == reminder.id && it.action == "MISSED" }
        assertEquals(1, missed.size)
        assertEquals(reminder.startDate, java.time.LocalDateTime.parse(missed.single().dueLocal).toLocalDate())
    }
}
