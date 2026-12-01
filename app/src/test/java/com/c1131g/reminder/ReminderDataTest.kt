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
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderDataTest {
    private lateinit var context: Context
    private val firstOwner = UUID.randomUUID().toString()
    private val secondOwner = UUID.randomUUID().toString()

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        ReminderData.showOwner(context, firstOwner)
    }

    @After fun tearDown() {
        ReminderData.showOwner(context, null)
    }

    private fun item(date: LocalDate = LocalDate.now().plusDays(1)) = ReminderItem(
        id = UUID.randomUUID().toString(), ownerId = firstOwner,
        title = "Call friend", kind = ReminderKind.FRIEND, note = "Ask about the trip",
        tags = listOf("friends"), startDate = date,
        time = LocalTime.of(8, 0), repeat = RepeatRule.ONCE,
    )

    @Test fun savedReminderRestoresForItsOwnerOnly() {
        val reminder = item()
        ReminderData.upsert(context, reminder)
        ReminderData.showOwner(context, null)
        ReminderData.showOwner(context, firstOwner)
        assertEquals(reminder, ReminderData.all(context, firstOwner).single())
        assertTrue(ReminderData.all(context, secondOwner).isEmpty())
    }

    @Test fun snoozeCanBeRestoredAndCompletionClearsOneTimeReminder() {
        val reminder = item(LocalDate.now().minusDays(1))
        ReminderData.upsert(context, reminder)
        assertEquals(reminder.id, ReminderData.all(context, firstOwner).single().id)
        ReminderData.snooze(context, firstOwner, reminder.id)
        val snoozed = ReminderData.all(context, firstOwner).single()
        assertNotNull("Snooze was not persisted: $snoozed; raw=${context.filesDir.resolve("reminders-$firstOwner.json").readText()}", snoozed.snoozedUntilMillis)
        assertTrue(snoozed.alertAt()!!.isAfter(java.time.LocalDateTime.now()))
        ReminderData.complete(context, firstOwner, reminder.id)
        val completed = ReminderData.all(context, firstOwner).single()
        assertNull(completed.snoozedUntilMillis)
        assertNull(completed.nextDue())
    }

    @Test fun deletingReminderRemovesItFromStorage() {
        val reminder = item()
        ReminderData.upsert(context, reminder)
        assertEquals(reminder.id, ReminderData.all(context, firstOwner).single().id)
        ReminderData.delete(context, firstOwner, reminder.id)
        assertTrue("Delete left ${ReminderData.all(context, firstOwner)}; raw=${context.filesDir.resolve("reminders-$firstOwner.json").readText()}", ReminderData.all(context, firstOwner).isEmpty())
    }
}
