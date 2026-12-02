package com.c1131g.reminder

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ReminderApplication::class)
class ReminderSyncTest {
    private val owner = UUID.randomUUID().toString()

    private fun database(context: Context) = Room.inMemoryDatabaseBuilder(context, ReminderDatabase::class.java).build()

    private fun item() = ReminderItem(
        UUID.randomUUID().toString(), owner, "Call friend", ReminderKind.FRIEND, "Discuss the trip",
        listOf("friends"), LocalDate.now().plusDays(2), LocalTime.of(8, 0), RepeatRule.ONCE,
    )

    @Test fun offlineCreateEditDeleteAndHistoryReachSecondDevice() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val first = database(context)
        val second = database(context)
        val cloud = FakeCloud()
        try {
            val reminder = item()
            first.dao().upsert(reminder.toEntity("2026-12-01T10:00:00Z"))
            assertTrue(first.dao().pending(owner).isNotEmpty())
            assertTrue(second.dao().all(owner).isEmpty())

            ReminderSync.syncDatabase(first, owner, cloud)
            ReminderSync.syncDatabase(second, owner, cloud)
            assertEquals(reminder, second.dao().all(owner).single().toItem())

            val onSecond = second.dao().find(owner, reminder.id)!!
            second.dao().upsert(onSecond.copy(title = "Call after dinner", updatedAt = "2026-12-01T10:01:00Z", pending = true))
            ReminderSync.syncDatabase(second, owner, cloud)
            ReminderSync.syncDatabase(first, owner, cloud)
            assertEquals("Call after dinner", first.dao().find(owner, reminder.id)?.title)

            val occurrence = OccurrenceEntity(UUID.randomUUID().toString(), owner, reminder.id,
                reminder.startDate.atTime(reminder.time).toString(), "COMPLETED", "2026-12-01T10:02:00Z")
            first.dao().upsertOccurrence(occurrence)
            ReminderSync.syncDatabase(first, owner, cloud)
            ReminderSync.syncDatabase(second, owner, cloud)
            assertEquals(occurrence.id, second.dao().allOccurrences(owner).single().id)

            val onFirst = first.dao().find(owner, reminder.id)!!
            first.dao().upsert(onFirst.copy(deletedAt = "2026-12-01T10:03:00Z", updatedAt = "2026-12-01T10:03:00Z", pending = true))
            ReminderSync.syncDatabase(first, owner, cloud)
            ReminderSync.syncDatabase(second, owner, cloud)
            assertEquals(onFirst.id, second.dao().all(owner).single().id)
            assertEquals("2026-12-01T10:03:00Z", second.dao().all(owner).single().deletedAt)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test fun newerOfflineEditWinsEvenIfOlderDeviceSyncsLast() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val first = database(context)
        val second = database(context)
        val cloud = FakeCloud()
        try {
            val reminder = item()
            first.dao().upsert(reminder.toEntity("2026-12-01T10:00:00Z"))
            ReminderSync.syncDatabase(first, owner, cloud)
            ReminderSync.syncDatabase(second, owner, cloud)
            first.dao().upsert(first.dao().find(owner, reminder.id)!!.copy(title = "Older", updatedAt = "2026-12-01T10:01:00Z", pending = true))
            second.dao().upsert(second.dao().find(owner, reminder.id)!!.copy(title = "Newer", updatedAt = "2026-12-01T10:02:00Z", pending = true))

            ReminderSync.syncDatabase(second, owner, cloud)
            ReminderSync.syncDatabase(first, owner, cloud)
            assertEquals("Newer", cloud.reminders(owner).single().title)
            assertEquals("Newer", first.dao().find(owner, reminder.id)?.title)
            assertFalse(first.dao().find(owner, reminder.id)!!.pending)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test fun failedUploadStaysPendingAndLaterSyncRecovers() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val first = database(context)
        val cloud = FakeCloud()
        try {
            first.dao().upsert(item().toEntity("2026-12-01T10:00:00Z"))
            cloud.failWrites = true
            val failure = runCatching { ReminderSync.syncDatabase(first, owner, cloud) }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertTrue(first.dao().pending(owner).isNotEmpty())
            cloud.failWrites = false
            ReminderSync.syncDatabase(first, owner, cloud)
            assertTrue(first.dao().pending(owner).isEmpty())
        } finally {
            first.close()
        }
    }

    @Test fun mediaAndSettingsAlsoSyncToSecondDevice() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val first = database(context)
        val second = database(context)
        val cloud = FakeCloud()
        try {
            first.dao().upsertMedia(MediaEntity(UUID.randomUUID().toString(), owner, "MOVIE", "Example film", updatedAt = "2026-12-01T10:00:00Z"))
            first.dao().upsertSettings(SuggestionSettingsEntity(owner, "18:30", "20:00", "2026-12-01T10:00:00Z"))
            assertNull(second.dao().settings(owner))
            ReminderSync.syncDatabase(first, owner, cloud)
            ReminderSync.syncDatabase(second, owner, cloud)
            assertEquals("Example film", second.dao().allMedia(owner).single().title)
            assertEquals("20:00", second.dao().settings(owner)?.weekendTime)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test fun largeMediaLibraryUploadsInBoundedBatches() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val first = database(context)
        val cloud = FakeCloud()
        try {
            repeat(205) { index ->
                first.dao().upsertMedia(MediaEntity(UUID.randomUUID().toString(), owner, "MOVIE", "Film $index",
                    updatedAt = "2026-12-01T10:00:00Z"))
            }
            ReminderSync.syncDatabase(first, owner, cloud)
            assertEquals(listOf(100, 100, 5), cloud.mediaBatchSizes)
            assertEquals(205, cloud.media(owner).size)
            assertTrue(first.dao().allMedia(owner).none { it.pending })
        } finally {
            first.close()
        }
    }

    private class FakeCloud : ReminderCloud {
        var failWrites = false
        val mediaBatchSizes = mutableListOf<Int>()
        private val reminders = mutableMapOf<String, RemoteReminder>()
        private val occurrences = mutableMapOf<String, RemoteOccurrence>()
        private val media = mutableMapOf<String, RemoteMedia>()
        private val settings = mutableMapOf<String, RemoteSuggestionSettings>()

        override suspend fun reminders(ownerId: String) = reminders.values.filter { it.ownerId == ownerId }
        override suspend fun saveReminder(item: RemoteReminder) {
            if (failWrites) throw IOException("Offline")
            val old = reminders[item.id]
            if (old == null || !newerVersion(old.updatedAt, item.updatedAt)) reminders[item.id] = item
        }
        override suspend fun occurrences(ownerId: String) = occurrences.values.filter { it.ownerId == ownerId }
        override suspend fun saveOccurrence(item: RemoteOccurrence) {
            if (failWrites) throw IOException("Offline")
            val old = occurrences[item.id]
            if (old == null || !newerVersion(old.updatedAt, item.updatedAt)) occurrences[item.id] = item
        }
        override suspend fun media(ownerId: String) = media.values.filter { it.ownerId == ownerId }
        override suspend fun saveMedia(item: RemoteMedia) {
            if (failWrites) throw IOException("Offline")
            val old = media[item.id]
            if (old == null || !newerVersion(old.updatedAt, item.updatedAt)) media[item.id] = item
        }
        override suspend fun saveMediaBatch(items: List<RemoteMedia>) {
            mediaBatchSizes.add(items.size)
            items.forEach { saveMedia(it) }
        }
        override suspend fun deleteAll(ownerId: String) {
            reminders.values.removeAll { it.ownerId == ownerId }
            occurrences.values.removeAll { it.ownerId == ownerId }
            media.values.removeAll { it.ownerId == ownerId }
            settings.remove(ownerId)
        }
        override suspend fun settings(ownerId: String) = settings[ownerId]
        override suspend fun saveSettings(item: RemoteSuggestionSettings) {
            if (failWrites) throw IOException("Offline")
            val old = settings[item.ownerId]
            if (old == null || !newerVersion(old.updatedAt, item.updatedAt)) settings[item.ownerId] = item
        }
    }
}
