package com.c1131g.reminder

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

/** A small boundary between sync rules and the hosted Supabase Data API. */
interface ReminderCloud {
    suspend fun reminders(ownerId: String): List<RemoteReminder>
    suspend fun saveReminder(item: RemoteReminder)
    suspend fun occurrences(ownerId: String): List<RemoteOccurrence>
    suspend fun saveOccurrence(item: RemoteOccurrence)
    suspend fun media(ownerId: String): List<RemoteMedia>
    suspend fun saveMedia(item: RemoteMedia)
    suspend fun saveMediaBatch(items: List<RemoteMedia>) { items.forEach { saveMedia(it) } }
    suspend fun settings(ownerId: String): RemoteSuggestionSettings?
    suspend fun saveSettings(item: RemoteSuggestionSettings)
    suspend fun deleteAll(ownerId: String)
}

class SupabaseReminderCloud(private val client: SupabaseClient) : ReminderCloud {
    private suspend inline fun <reified T> loadAll(table: String, ownerId: String): List<T> {
        val all = mutableListOf<T>()
        var start = 0L
        do {
            val page = client.from(table).select {
                filter { eq("owner_id", ownerId) }
                order("id", Order.ASCENDING)
                range(start..start + 499)
            }.decodeList<T>()
            all.addAll(page)
            start += page.size
        } while (page.size == 500)
        return all
    }

    override suspend fun reminders(ownerId: String) = loadAll<RemoteReminder>("reminders", ownerId)
    override suspend fun saveReminder(item: RemoteReminder) { client.from("reminders").upsert(item) }
    override suspend fun occurrences(ownerId: String) = loadAll<RemoteOccurrence>("reminder_occurrences", ownerId)
    override suspend fun saveOccurrence(item: RemoteOccurrence) { client.from("reminder_occurrences").upsert(item) }
    override suspend fun media(ownerId: String) = loadAll<RemoteMedia>("media_items", ownerId)
    override suspend fun saveMedia(item: RemoteMedia) { client.from("media_items").upsert(item) }
    override suspend fun saveMediaBatch(items: List<RemoteMedia>) {
        if (items.isNotEmpty()) client.from("media_items").upsert(items)
    }
    override suspend fun settings(ownerId: String) = client.from("suggestion_settings")
        .select { filter { eq("owner_id", ownerId) } }.decodeList<RemoteSuggestionSettings>().firstOrNull()
    override suspend fun saveSettings(item: RemoteSuggestionSettings) { client.from("suggestion_settings").upsert(item) }
    override suspend fun deleteAll(ownerId: String) {
        // Occurrences first so a failure halfway never leaves history pointing at a missing reminder.
        listOf("reminder_occurrences", "reminders", "media_items", "suggestion_settings").forEach { table ->
            client.from(table).delete { filter { eq("owner_id", ownerId) } }
        }
    }
}
