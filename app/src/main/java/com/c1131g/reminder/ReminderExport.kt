package com.c1131g.reminder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Portable, owner-scoped snapshot. Includes local changes that are still waiting to sync. */
object ReminderExport {
    suspend fun create(context: Context, ownerId: String): String {
        val dao = ReminderDatabase.get(context).dao()
        val reminders = dao.all(ownerId)
        val occurrences = dao.allOccurrences(ownerId)
        val media = dao.allMedia(ownerId)
        val settings = dao.settings(ownerId)
        return JSONObject().apply {
            put("format", "crem-export")
            put("version", 1)
            put("exportedAt", Instant.now().toString())
            put("reminders", JSONArray().apply { reminders.forEach { row -> put(JSONObject().apply {
                put("id", row.id); put("title", row.title); put("kind", row.kind)
                put("note", row.note); put("tags", JSONArray(row.tagsJson))
                put("startDate", row.startDate); put("time", row.time); put("repeat", row.repeat)
                put("weekdayMask", row.weekdayMask); put("completedThrough", row.completedThrough)
                put("deletedAt", row.deletedAt)
            }) } })
            put("occurrences", JSONArray().apply { occurrences.forEach { row -> put(JSONObject().apply {
                put("id", row.id); put("reminderId", row.reminderId); put("dueLocal", row.dueLocal)
                put("action", row.action); put("occurredAt", row.occurredAt); put("discussionNote", row.discussionNote)
            }) } })
            put("media", JSONArray().apply { media.forEach { row -> put(JSONObject().apply {
                put("id", row.id); put("type", row.mediaType); put("title", row.title)
                put("tags", JSONArray(row.tagsJson)); put("watchedAt", row.watchedAt)
                put("rating", row.rating); put("review", row.reviewNote); put("deletedAt", row.deletedAt)
            }) } })
            if (settings != null) put("suggestionTimes", JSONObject().apply {
                put("weekday", settings.weekdayTime); put("weekend", settings.weekendTime)
            })
        }.toString(2)
    }
}
