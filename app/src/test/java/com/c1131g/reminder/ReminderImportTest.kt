package com.c1131g.reminder

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ReminderApplication::class)
class ReminderImportTest {
    private val oldOwner = UUID.randomUUID().toString()
    private val newOwner = UUID.randomUUID().toString()
    private val reminderId = UUID.randomUUID().toString()
    private val due = "2026-12-01T08:00"

    private fun reminder(owner: String = oldOwner, id: String = reminderId, updatedAt: String = "2026-12-01T10:00:00Z") =
        RemoteReminder(id, owner, "Call Sam", "FRIEND", "Trip", listOf("friends"), "2026-12-01", "08:00",
            "WEEKLY", 0, updatedAt = updatedAt)

    private fun export(
        reminders: List<RemoteReminder> = listOf(reminder()),
        occurrences: List<RemoteOccurrence> = emptyList(),
        media: List<RemoteMedia> = emptyList(),
        settings: RemoteSuggestionSettings? = null,
    ) = CremExport(exportedAt = "2026-12-02T00:00:00Z", reminders = reminders, occurrences = occurrences,
        media = media, suggestionSettings = settings)

    private val empty = LocalRows(emptyMap(), emptyMap(), emptyMap(), null)

    @Test fun otherAccountsRowsGetStableNewIdsAndStayLinked() {
        val completed = RemoteOccurrence(UUID.randomUUID().toString(), oldOwner, reminderId, due, "COMPLETED",
            "2026-12-01T09:00:00Z", "Talked about the trip", "2026-12-01T09:00:00Z")
        val snoozed = completed.copy(id = UUID.randomUUID().toString(), action = "SNOOZED")
        val film = RemoteMedia(UUID.randomUUID().toString(), oldOwner, "MOVIE", "Heat", emptyList(), reviewNote = "",
            suggestionCycle = 1, updatedAt = "2026-12-01T10:00:00Z")
        val file = export(occurrences = listOf(completed, snoozed), media = listOf(film),
            settings = RemoteSuggestionSettings(oldOwner, "20:00", "18:00", "2026-12-01T10:00:00Z"))

        val plan = planImport(file, newOwner, empty)
        val again = planImport(file, newOwner, empty)

        val newReminder = plan.reminders.single()
        assertNotEquals(reminderId, newReminder.id)
        assertEquals(newOwner, newReminder.ownerId)
        assertEquals(plan, again)
        assertTrue(plan.occurrences.all { it.ownerId == newOwner && it.reminderId == newReminder.id })
        // Completed rows use the same id the app gives a completion, so a later tap can't duplicate it.
        assertEquals(
            occurrenceId("COMPLETED", newOwner, newReminder.id, LocalDateTime.parse(due)),
            plan.occurrences.first { it.action == "COMPLETED" }.id,
        )
        assertNotEquals(snoozed.id, plan.occurrences.first { it.action == "SNOOZED" }.id)
        assertEquals(newOwner, plan.media.single().ownerId)
        assertNotEquals(film.id, plan.media.single().id)
        assertEquals(newOwner, plan.settings?.ownerId)
        assertEquals(RemoteSuggestionSettings(newOwner, "20:00", "18:00", "2026-12-01T10:00:00Z"), plan.settings)
    }

    @Test fun sameAccountKeepsIds() {
        val plan = planImport(export(listOf(reminder(owner = newOwner))), newOwner, empty)
        assertEquals(reminderId, plan.reminders.single().id)
    }

    @Test fun asNewOrNewerLocalRowsStayAndOlderOnesAreReplaced() {
        val file = export(listOf(reminder(updatedAt = "2026-12-01T10:00:00Z")),
            settings = RemoteSuggestionSettings(oldOwner, "20:00", "18:00", "2026-12-01T10:00:00Z"))
        val newId = planImport(file, newOwner, empty).reminders.single().id

        val sameAge = LocalRows(mapOf(newId to "2026-12-01T10:00:00Z"), emptyMap(), emptyMap(), "2026-12-01T10:00:00Z")
        val keep = planImport(file, newOwner, sameAge)
        assertTrue(keep.reminders.isEmpty())
        assertNull(keep.settings)
        assertEquals(0, keep.summary.total)

        val older = LocalRows(mapOf(newId to "2026-12-01T09:59:59Z"), emptyMap(), emptyMap(), "2026-12-01T09:00:00Z")
        val replace = planImport(file, newOwner, older)
        assertEquals(newId, replace.reminders.single().id)
        assertEquals(1, replace.summary.settings)
    }

    @Test fun historyWithoutItsReminderIsLeftOut() {
        val orphan = RemoteOccurrence(UUID.randomUUID().toString(), oldOwner, UUID.randomUUID().toString(), due,
            "MISSED", "2026-12-01T09:00:00Z", "", "2026-12-01T09:00:00Z")
        assertTrue(planImport(export(occurrences = listOf(orphan)), newOwner, empty).occurrences.isEmpty())
    }

    @Test fun refusesFilesThatAreNotCurrentExports() {
        val notExport = assertThrows(ImportException::class.java) { parseExport("""{"tasks": []}""") }
        assertEquals("This file isn't a Crem export.", notExport.message)
        assertThrows(ImportException::class.java) { parseExport("not json") }
        val newer = assertThrows(ImportException::class.java) { parseExport("""{"format":"crem-export","version":3}""") }
        assertEquals("This export came from a newer Crem. Update the app first.", newer.message)
        assertThrows(ImportException::class.java) { parseExport("""{"format":"crem-export","version":1,"reminders":[]}""") }
    }

    @Test fun cloudRowShowsProjectRef() {
        assertEquals("abcdefghijklmnopqrst", cloudProject("https://abcdefghijklmnopqrst.supabase.co"))
        assertEquals("Not set", cloudProject(""))
    }

    @Test fun exportThenImportIntoNewAccountQueuesEverythingToUpload() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val dao = ReminderDatabase.get(context).dao()
        dao.upsert(reminder().toLocal().copy(pending = true, lastSyncedAt = null))
        dao.upsertOccurrence(RemoteOccurrence(UUID.randomUUID().toString(), oldOwner, reminderId, due, "COMPLETED",
            "2026-12-01T09:00:00Z", "", "2026-12-01T09:00:00Z").toLocal())
        dao.upsertMedia(MediaEntity(UUID.randomUUID().toString(), oldOwner, "SERIES", "Dark", updatedAt = "2026-12-01T10:00:00Z"))

        val text = ReminderExport.create(context, oldOwner)
        val first = ReminderExport.import(context, newOwner, text)
        assertEquals(ImportSummary(1, 1, 1, 0), first)
        assertEquals(0, ReminderExport.import(context, newOwner, text).total)

        val imported = dao.all(newOwner).single()
        assertTrue(imported.pending)
        assertNull(imported.lastSyncedAt)
        assertEquals(imported.id, dao.allOccurrences(newOwner).single().reminderId)
        assertTrue(dao.allOccurrences(newOwner).single().pending)
        assertTrue(dao.allMedia(newOwner).single().pending)
        // Nothing of the old account was touched.
        assertEquals(1, dao.all(oldOwner).size)
    }
}
