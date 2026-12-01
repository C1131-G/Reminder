package com.c1131g.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FriendHistoryAndroidTest {
    @Test fun completedCallKeepsItsEditableDiscussionNote() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = UUID.randomUUID().toString()
        val friend = ReminderItem(UUID.randomUUID().toString(), owner, "Asha", ReminderKind.FRIEND,
            "Ask about work", emptyList(), LocalDate.now().minusDays(7), LocalTime.of(8, 0), RepeatRule.WEEKLY)
        ReminderData.upsert(context, friend)
        ReminderData.complete(context, owner, friend.id, "Talked about work")
        val dao = ReminderDatabase.get(context).dao()
        val call = dao.allOccurrences(owner).single { it.action == "COMPLETED" }
        assertEquals("Talked about work", call.discussionNote)
        ReminderData.updateDiscussionNote(context, owner, call.id, "Planned a visit")
        assertEquals("Planned a visit", dao.findOccurrence(owner, call.id)?.discussionNote)
        ReminderAlarms.cancel(context, friend.id)
    }
}
