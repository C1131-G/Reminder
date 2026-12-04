package com.c1131g.reminder

import android.content.Context
import android.content.Intent
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaSuggestionAndroidTest {
    @Test
    fun scheduledBroadcastPicksOneUnwatchedTitleForToday() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val owner = UUID.randomUUID().toString()
            val date = LocalDate.now()
            val type = suggestionType(date)
            val item = MediaEntity(UUID.randomUUID().toString(), owner, type, "CI daily pick",
                updatedAt = Instant.now().toString())
            val dao = ReminderDatabase.get(context).dao()
            dao.upsertMedia(item)
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                InstrumentationRegistry.getInstrumentation().uiAutomation
                    .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
            }
            context.getSharedPreferences("reminder-session", Context.MODE_PRIVATE).edit()
                .putString("owner-id", owner).commit()
            try {
                context.sendBroadcast(Intent(context, MediaSuggestionReceiver::class.java).apply {
                    action = MediaSuggestionAlarms.actionFire
                    putExtra(MediaSuggestionAlarms.extraOwner, owner)
                    putExtra(MediaSuggestionAlarms.extraDate, date.toString())
                })
                withTimeout(10_000) {
                    while (dao.findMedia(owner, item.id)?.suggestionCycle != 1) delay(100)
                }
                assertEquals(1, dao.findMedia(owner, item.id)?.suggestionCycle)
                assertEquals(item.id, context.getSharedPreferences("media-suggestion", Context.MODE_PRIVATE)
                    .getString("id-$owner", null))
                assertTrue(dao.findMedia(owner, item.id)?.pending == true)
                val manager = context.getSystemService(NotificationManager::class.java)
                withTimeout(5_000) {
                    while (manager.activeNotifications.none { it.notification.extras.getString(Notification.EXTRA_TEXT) == item.title }) delay(100)
                }
            } finally {
                MediaSuggestionAlarms.cancel(context)
                context.getSharedPreferences("reminder-session", Context.MODE_PRIVATE).edit().remove("owner-id").commit()
            }
        }
    }
}
