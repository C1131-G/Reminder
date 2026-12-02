package com.c1131g.reminder

import android.content.Context
import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

private const val EXPORT_FORMAT = "crem-export"
private const val EXPORT_VERSION = 2

/** Every record of one account, in the same shape as its Supabase rows, including changes not yet synced. */
@Serializable
data class CremExport(
    val format: String = EXPORT_FORMAT,
    val version: Int = EXPORT_VERSION,
    val exportedAt: String,
    val reminders: List<RemoteReminder>,
    val occurrences: List<RemoteOccurrence>,
    val media: List<RemoteMedia>,
    val suggestionSettings: RemoteSuggestionSettings? = null,
)

/** The file isn't a Crem export, or it came from a different version of the app. */
class ImportException(message: String) : Exception(message)

/** What an import wrote, for the message shown afterwards. */
data class ImportSummary(val reminders: Int, val history: Int, val titles: Int, val settings: Int) {
    val total get() = reminders + history + titles + settings
}

/** Ids and edit times of what this account already has on the phone. */
data class LocalRows(
    val reminders: Map<String, String>,
    val occurrences: Map<String, String>,
    val media: Map<String, String>,
    val settingsUpdatedAt: String?,
)

/** The rows to write; anything the phone already has in an as new or newer copy is left out. */
data class ImportPlan(
    val reminders: List<RemoteReminder>,
    val occurrences: List<RemoteOccurrence>,
    val media: List<RemoteMedia>,
    val settings: RemoteSuggestionSettings?,
) {
    val summary get() = ImportSummary(reminders.size, occurrences.size, media.size, if (settings == null) 0 else 1)
}

private val exportJson = Json { prettyPrint = true; encodeDefaults = true }
private val importJson = Json { ignoreUnknownKeys = true }

object ReminderExport {
    suspend fun create(context: Context, ownerId: String): String {
        val db = ReminderDatabase.get(context)
        val dao = db.dao()
        return db.withTransaction {
            exportJson.encodeToString(
                CremExport.serializer(),
                CremExport(
                    exportedAt = Instant.now().toString(),
                    reminders = dao.all(ownerId).map(ReminderEntity::toRemote),
                    occurrences = dao.allOccurrences(ownerId).map(OccurrenceEntity::toRemote),
                    media = dao.allMedia(ownerId).map(MediaEntity::toRemote),
                    suggestionSettings = dao.settings(ownerId)?.toRemote(),
                ),
            )
        }
    }

    /**
     * Brings an export into this account without deleting anything. Every written row is queued to
     * upload, so a new or empty Supabase project fills up on the next sync.
     */
    suspend fun import(context: Context, ownerId: String, text: String): ImportSummary {
        val export = parseExport(text)
        val db = ReminderDatabase.get(context)
        val dao = db.dao()
        return db.withTransaction {
            val local = LocalRows(
                dao.all(ownerId).associate { it.id to it.updatedAt },
                dao.allOccurrences(ownerId).associate { it.id to it.updatedAt },
                dao.allMedia(ownerId).associate { it.id to it.updatedAt },
                dao.settings(ownerId)?.updatedAt,
            )
            val plan = planImport(export, ownerId, local)
            plan.reminders.forEach { dao.upsert(it.toLocal().copy(lastSyncedAt = null, pending = true)) }
            plan.occurrences.forEach { dao.upsertOccurrence(it.toLocal().copy(lastSyncedAt = null, pending = true)) }
            plan.media.forEach { dao.upsertMedia(it.toLocal().copy(lastSyncedAt = null, pending = true)) }
            plan.settings?.let { dao.upsertSettings(it.toLocal().copy(lastSyncedAt = null, pending = true)) }
            plan.summary
        }
    }
}

fun parseExport(text: String): CremExport {
    val root = runCatching { importJson.parseToJsonElement(text).jsonObject }.getOrNull()
    val format = root?.get("format")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
    val version = root?.get("version")?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }
    if (root == null || format != EXPORT_FORMAT || version == null) throw ImportException("This file isn't a Crem export.")
    if (version > EXPORT_VERSION) throw ImportException("This export came from a newer Crem. Update the app first.")
    if (version < EXPORT_VERSION) {
        throw ImportException("This export came from an older Crem that didn't save everything. Export again from the latest Crem.")
    }
    return try {
        importJson.decodeFromJsonElement(CremExport.serializer(), root)
    } catch (_: Exception) {
        throw ImportException("This export is damaged. Export again and try that file.")
    }
}

/**
 * Rows already here that are as new or newer stay as they are. Rows from another account (as after
 * a Supabase switch) get ids derived from the old ones, so they never collide with that account's
 * cloud rows, importing the same file twice updates rather than duplicates, and history stays
 * linked to its reminder.
 */
fun planImport(export: CremExport, ownerId: String, local: LocalRows): ImportPlan {
    fun id(rowOwner: String, old: String) =
        if (rowOwner == ownerId) old else UUID.nameUUIDFromBytes("import:$ownerId:$old".toByteArray(Charsets.UTF_8)).toString()

    fun newer(incoming: String, existing: String?) =
        existing == null || runCatching { newerVersion(incoming, existing) }.getOrDefault(false)

    val reminders = export.reminders.mapNotNull { row ->
        val newId = id(row.ownerId, row.id)
        if (!newer(row.updatedAt, local.reminders[newId])) null else row.copy(id = newId, ownerId = ownerId)
    }

    // Supabase refuses history whose reminder it doesn't have, so only keep history with a reminder.
    val knownReminders = local.reminders.keys + export.reminders.map { id(it.ownerId, it.id) }
    val occurrences = export.occurrences.mapNotNull { row ->
        val reminderId = id(row.ownerId, row.reminderId)
        if (reminderId !in knownReminders) return@mapNotNull null
        // Completed and missed rows are keyed by reminder and due time; match on that, as the app does.
        val due = runCatching { LocalDateTime.parse(row.dueLocal) }.getOrNull()
        val newId = when {
            row.ownerId == ownerId -> row.id
            row.action != "SNOOZED" && due != null -> occurrenceId(row.action, ownerId, reminderId, due)
            else -> id(row.ownerId, row.id)
        }
        if (!newer(row.updatedAt, local.occurrences[newId])) null
        else row.copy(id = newId, ownerId = ownerId, reminderId = reminderId)
    }

    val media = export.media.mapNotNull { row ->
        val newId = id(row.ownerId, row.id)
        if (!newer(row.updatedAt, local.media[newId])) null else row.copy(id = newId, ownerId = ownerId)
    }

    val settings = export.suggestionSettings
        ?.takeIf { newer(it.updatedAt, local.settingsUpdatedAt) }
        ?.copy(ownerId = ownerId)

    return ImportPlan(reminders, occurrences, media, settings)
}
