package com.c1131g.reminder

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

/** Room is the offline source of truth. A legacy JSON file is imported once per owner. */
/** Completed and missed rows get one id per reminder and due time, so two devices agree on it. */
internal fun occurrenceId(action: String, ownerId: String, reminderId: String, due: LocalDateTime): String =
    UUID.nameUUIDFromBytes("$action:$ownerId:$reminderId:$due".toByteArray(Charsets.UTF_8)).toString()

object ReminderData {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observer: Job? = null
    private var visibleOwner: String? = null
    private val mutableItems = MutableStateFlow<List<ReminderItem>>(emptyList())
    val items = mutableItems.asStateFlow()
    private val mutableOccurrences = MutableStateFlow<List<OccurrenceEntity>>(emptyList())
    val occurrences = mutableOccurrences.asStateFlow()
    private val mutableHistoryItems = MutableStateFlow<List<ReminderEntity>>(emptyList())
    val historyItems = mutableHistoryItems.asStateFlow()

    suspend fun showOwner(context: Context, ownerId: String?) {
        val previous = visibleOwner
        observer?.cancel()
        observer = null
        if (ownerId == null) {
            mutableItems.value.forEach { ReminderAlarms.cancel(context, it.id); ReminderAlarms.dismiss(context, it.id) }
            visibleOwner = null
            mutableItems.value = emptyList()
            mutableOccurrences.value = emptyList()
            mutableHistoryItems.value = emptyList()
            return
        }
        if (previous != null && previous != ownerId) {
            mutableItems.value.forEach { ReminderAlarms.cancel(context, it.id); ReminderAlarms.dismiss(context, it.id) }
        }
        visibleOwner = ownerId
        ReminderSync.restoreStatus(context, ownerId)
        migrateLegacy(context, ownerId)
        recordMissed(context, ownerId)
        val dao = ReminderDatabase.get(context).dao()
        mutableItems.value = dao.all(ownerId).filter { it.deletedAt == null }.map(ReminderEntity::toItem)
        mutableOccurrences.value = dao.allOccurrences(ownerId).sortedByDescending { it.occurredAt }
        mutableHistoryItems.value = dao.all(ownerId)
        ReminderAlarms.scheduleAll(context, mutableItems.value)
        observer = scope.launch {
            launch {
                dao.observeActive(ownerId).collect { rows ->
                    if (visibleOwner == ownerId) {
                        val next = rows.map(ReminderEntity::toItem)
                        val nextIds = next.mapTo(mutableSetOf()) { it.id }
                        mutableItems.value.filter { it.id !in nextIds }.forEach {
                            ReminderAlarms.cancel(context, it.id)
                            ReminderAlarms.dismiss(context, it.id)
                        }
                        mutableItems.value = next
                        ReminderAlarms.scheduleAll(context, mutableItems.value)
                    }
                }
            }
            launch {
                dao.observeOccurrences(ownerId).collect { rows ->
                    if (visibleOwner == ownerId) mutableOccurrences.value = rows
                }
            }
            launch {
                dao.observeAll(ownerId).collect { rows ->
                    if (visibleOwner == ownerId) mutableHistoryItems.value = rows
                }
            }
        }
        ReminderSync.schedule(context)
    }

    suspend fun all(context: Context, ownerId: String): List<ReminderItem> =
        ReminderDatabase.get(context).dao().all(ownerId).filter { it.deletedAt == null }.map(ReminderEntity::toItem)

    suspend fun recordMissed(context: Context, ownerId: String) = recordMissed(ReminderDatabase.get(context), ownerId)

    internal suspend fun recordMissed(db: ReminderDatabase, ownerId: String) {
        db.withTransaction {
            val dao = db.dao()
            val recorded = dao.allOccurrences(ownerId).filter { it.action == "MISSED" }
                .map { it.reminderId to LocalDateTime.parse(it.dueLocal) }.toSet()
            dao.all(ownerId).filter { it.deletedAt == null }.forEach { row ->
                val item = row.toItem()
                val due = item.nextDue() ?: return@forEach
                if (item.alertAt()?.isBefore(LocalDate.now().atStartOfDay()) == true && (item.id to due) !in recorded) {
                    val stamp = Instant.now().toString()
                    dao.upsertOccurrence(OccurrenceEntity(occurrenceId("MISSED", ownerId, item.id, due), ownerId, item.id, due.toString(), "MISSED", stamp))
                }
            }
        }
    }

    suspend fun upsert(context: Context, item: ReminderItem) {
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val before = db.dao().find(item.ownerId, item.id)
            db.dao().upsert(item.toEntity(Instant.now().toString(), before?.lastSyncedAt))
        }
        ReminderAlarms.schedule(context, item)
        ReminderSync.schedule(context)
    }

    /** Wipes this account's records from Supabase, then from this phone. Nothing local is lost if the server call fails. */
    suspend fun deleteAll(context: Context, ownerId: String, cloud: ReminderCloud) {
        cloud.deleteAll(ownerId)
        val db = ReminderDatabase.get(context)
        val ids = db.dao().all(ownerId).map { it.id }
        db.withTransaction {
            db.dao().deleteOccurrences(ownerId)
            db.dao().deleteReminders(ownerId)
            db.dao().deleteMedia(ownerId)
            db.dao().deleteSettings(ownerId)
        }
        ids.forEach { ReminderAlarms.cancel(context, it); ReminderAlarms.dismiss(context, it) }
        MediaSuggestionAlarms.cancel(context)
    }

    suspend fun delete(context: Context, ownerId: String, id: String) {
        val db = ReminderDatabase.get(context)
        val deleted = db.withTransaction {
            val before = db.dao().find(ownerId, id) ?: return@withTransaction false
            val stamp = Instant.now().toString()
            db.dao().upsert(before.copy(updatedAt = stamp, deletedAt = stamp, pending = true))
            true
        }
        if (!deleted) return
        ReminderAlarms.cancel(context, id)
        ReminderAlarms.dismiss(context, id)
        ReminderSync.schedule(context)
    }

    suspend fun complete(context: Context, ownerId: String, id: String, discussionNote: String = "") {
        val db = ReminderDatabase.get(context)
        val next = db.withTransaction {
            val dao = db.dao()
            val before = dao.find(ownerId, id) ?: return@withTransaction null
            if (before.deletedAt != null) return@withTransaction null
            val original = before.toItem()
            val due = original.nextDue() ?: return@withTransaction null
            if (due.isAfter(LocalDateTime.now())) return@withTransaction null
            val stamp = Instant.now().toString()
            val through = if (original.repeat == RepeatRule.ONCE) due.toLocalDate() else maxOf(due.toLocalDate(), LocalDate.now())
            val updated = original.copy(completedThrough = through, snoozedUntilMillis = null)
            dao.upsert(updated.toEntity(stamp, before.lastSyncedAt))
            dao.upsertOccurrence(OccurrenceEntity(occurrenceId("COMPLETED", ownerId, id, due), ownerId, id, due.toString(), "COMPLETED", stamp, discussionNote))
            updated
        } ?: return
        ReminderAlarms.schedule(context, next)
        ReminderAlarms.dismiss(context, id)
        ReminderSync.schedule(context)
    }

    suspend fun snooze(context: Context, ownerId: String, id: String) {
        val db = ReminderDatabase.get(context)
        val next = db.withTransaction {
            val dao = db.dao()
            val before = dao.find(ownerId, id) ?: return@withTransaction null
            if (before.deletedAt != null) return@withTransaction null
            val original = before.toItem()
            val due = original.nextDue() ?: return@withTransaction null
            val stamp = Instant.now().toString()
            val alertMillis = original.alertAt()?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
            val base = maxOf(System.currentTimeMillis(), alertMillis)
            val updated = original.copy(snoozedUntilMillis = base + 15 * 60_000L)
            dao.upsert(updated.toEntity(stamp, before.lastSyncedAt))
            dao.upsertOccurrence(OccurrenceEntity(UUID.randomUUID().toString(), ownerId, id, due.toString(), "SNOOZED", stamp))
            updated
        } ?: return
        ReminderAlarms.schedule(context, next)
        ReminderAlarms.dismiss(context, id)
        ReminderSync.schedule(context)
    }

    suspend fun updateDiscussionNote(context: Context, ownerId: String, occurrenceId: String, note: String) {
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val dao = db.dao()
            val occurrence = dao.findOccurrence(ownerId, occurrenceId) ?: return@withTransaction
            val reminder = dao.find(ownerId, occurrence.reminderId) ?: return@withTransaction
            if (occurrence.action != "COMPLETED" || reminder.kind != ReminderKind.FRIEND.name) return@withTransaction
            dao.upsertOccurrence(occurrence.copy(discussionNote = note.trim(), updatedAt = Instant.now().toString(), pending = true))
        }
        ReminderSync.schedule(context)
    }

    private suspend fun migrateLegacy(context: Context, ownerId: String) {
        val preferences = context.getSharedPreferences("reminder-migration", Context.MODE_PRIVATE)
        if (preferences.getBoolean(ownerId, false)) return
        val file = context.filesDir.resolve("reminders-${UUID.fromString(ownerId)}.json")
        if (file.exists()) {
            val array = JSONArray(file.readText())
            val dao = ReminderDatabase.get(context).dao()
            for (index in 0 until array.length()) {
                val row = array.getJSONObject(index)
                val item = ReminderItem(
                    id = row.getString("id"), ownerId = ownerId,
                    title = row.getString("title"), kind = ReminderKind.valueOf(row.getString("kind")),
                    note = row.optString("note"),
                    tags = row.optJSONArray("tags")?.let { tags -> (0 until tags.length()).map(tags::getString) } ?: emptyList(),
                    startDate = LocalDate.parse(row.getString("date")), time = LocalTime.parse(row.getString("time")),
                    repeat = RepeatRule.valueOf(row.getString("repeat")), weekdayMask = row.optInt("weekdays"),
                    completedThrough = row.optString("completed").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    snoozedUntilMillis = row.optLong("snoozed").takeIf { it > 0 },
                )
                if (dao.find(ownerId, item.id) == null) dao.upsert(item.toEntity(Instant.now().toString()))
            }
        }
        preferences.edit().putBoolean(ownerId, true).apply()
    }
}
