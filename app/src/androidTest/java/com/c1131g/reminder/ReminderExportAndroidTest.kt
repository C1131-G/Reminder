package com.c1131g.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderExportAndroidTest {
    @Test fun exportContainsOnlySignedInOwnersRecords() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val dao = ReminderDatabase.get(context).dao()
        dao.upsert(ReminderEntity(UUID.randomUUID().toString(), owner, "Private birthday", "BIRTHDAY", "Wish them",
            "[]", "1990-06-20", "08:00", "YEARLY", 0, null, null, Instant.now().toString()))
        dao.upsert(ReminderEntity(UUID.randomUUID().toString(), other, "Other account secret", "FRIEND", "Secret",
            "[]", "2026-12-01", "08:00", "WEEKLY", 0, null, null, Instant.now().toString()))
        val output = ReminderExport.create(context, owner)
        val json = JSONObject(output)
        assertEquals("crem-export", json.getString("format"))
        assertEquals(1, json.getJSONArray("reminders").length())
        assertTrue(output.contains("Private birthday"))
        assertFalse(output.contains("Other account secret"))
    }
}
