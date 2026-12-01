package com.c1131g.reminder

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDateTime

@Serializable
data class RemoteReminder(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    val title: String,
    val kind: String,
    val note: String,
    val tags: List<String>,
    @SerialName("start_date") val startDate: String,
    @SerialName("local_time") val time: String,
    @SerialName("repeat_rule") val repeat: String,
    @SerialName("weekday_mask") val weekdayMask: Int,
    @SerialName("completed_through") val completedThrough: String? = null,
    @SerialName("snoozed_until") val snoozedUntil: String? = null,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

fun ReminderEntity.toRemote() = RemoteReminder(
    id, ownerId, title, kind, note,
    JSONArray(tagsJson).let { array -> (0 until array.length()).map(array::getString) },
    startDate, time, repeat, weekdayMask, completedThrough,
    snoozedUntilMillis?.let { Instant.ofEpochMilli(it).toString() }, updatedAt, deletedAt,
)

fun RemoteReminder.toLocal() = ReminderEntity(
    id, ownerId, title, kind, note, JSONArray(tags).toString(), startDate, time,
    repeat, weekdayMask, completedThrough, snoozedUntil?.let { Instant.parse(it).toEpochMilli() },
    updatedAt, deletedAt, lastSyncedAt = updatedAt, pending = false,
)

@Serializable
data class RemoteOccurrence(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("reminder_id") val reminderId: String,
    @SerialName("due_local") val dueLocal: String,
    val action: String,
    @SerialName("occurred_at") val occurredAt: String,
    @SerialName("discussion_note") val discussionNote: String,
    @SerialName("updated_at") val updatedAt: String,
)

fun OccurrenceEntity.toRemote() = RemoteOccurrence(
    id, ownerId, reminderId, dueLocal, action, occurredAt, discussionNote, updatedAt,
)

fun RemoteOccurrence.toLocal() = OccurrenceEntity(
    id, ownerId, reminderId, dueLocal, action, occurredAt, discussionNote, updatedAt,
    lastSyncedAt = updatedAt, pending = false,
)

@Serializable
data class RemoteMedia(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("media_type") val mediaType: String,
    val title: String,
    val tags: List<String>,
    @SerialName("watched_at") val watchedAt: String? = null,
    val rating: Int? = null,
    @SerialName("review_note") val reviewNote: String,
    @SerialName("suggestion_cycle") val suggestionCycle: Int,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

fun MediaEntity.toRemote() = RemoteMedia(
    id, ownerId, mediaType, title,
    JSONArray(tagsJson).let { array -> (0 until array.length()).map(array::getString) },
    watchedAt, rating, reviewNote, suggestionCycle, updatedAt, deletedAt,
)

fun RemoteMedia.toLocal() = MediaEntity(
    id, ownerId, mediaType, title, JSONArray(tags).toString(), watchedAt, rating,
    reviewNote, suggestionCycle, updatedAt, deletedAt, lastSyncedAt = updatedAt, pending = false,
)

@Serializable
data class RemoteSuggestionSettings(
    @SerialName("owner_id") val ownerId: String,
    @SerialName("weekday_time") val weekdayTime: String,
    @SerialName("weekend_time") val weekendTime: String,
    @SerialName("updated_at") val updatedAt: String,
)

fun SuggestionSettingsEntity.toRemote() = RemoteSuggestionSettings(ownerId, weekdayTime, weekendTime, updatedAt)
fun RemoteSuggestionSettings.toLocal() = SuggestionSettingsEntity(ownerId, weekdayTime, weekendTime, updatedAt, updatedAt, false)

/** Used for a local dirty row and the last version downloaded from another device. */
fun newerVersion(local: String, remote: String): Boolean = Instant.parse(local).isAfter(Instant.parse(remote))
