package com.c1131g.reminder

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val title: String,
    val kind: String,
    val note: String,
    val tagsJson: String,
    val startDate: String,
    val time: String,
    val repeat: String,
    val weekdayMask: Int,
    val completedThrough: String?,
    val snoozedUntilMillis: Long?,
    val updatedAt: String,
    val deletedAt: String? = null,
    val lastSyncedAt: String? = null,
    val pending: Boolean = true,
)

fun ReminderEntity.toItem() = ReminderItem(
    id, ownerId, title, ReminderKind.valueOf(kind), note,
    JSONArray(tagsJson).let { array -> (0 until array.length()).map(array::getString) },
    LocalDate.parse(startDate), LocalTime.parse(time), RepeatRule.valueOf(repeat),
    weekdayMask, completedThrough?.let(LocalDate::parse), snoozedUntilMillis,
)

fun ReminderItem.toEntity(stamp: String, lastSyncedAt: String? = null) = ReminderEntity(
    id, ownerId, title, kind.name, note, JSONArray(tags).toString(),
    startDate.toString(), time.toString(), repeat.name, weekdayMask,
    completedThrough?.toString(), snoozedUntilMillis, stamp, lastSyncedAt = lastSyncedAt,
)

@Entity(tableName = "reminder_occurrences")
data class OccurrenceEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val reminderId: String,
    val dueLocal: String,
    val action: String,
    val occurredAt: String,
    val discussionNote: String = "",
    val updatedAt: String = occurredAt,
    val lastSyncedAt: String? = null,
    val pending: Boolean = true,
)

@Entity(tableName = "media_items")
data class MediaEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val mediaType: String,
    val title: String,
    val tagsJson: String = "[]",
    val watchedAt: String? = null,
    val rating: Int? = null,
    val reviewNote: String = "",
    val suggestionCycle: Int = 0,
    val updatedAt: String,
    val deletedAt: String? = null,
    val lastSyncedAt: String? = null,
    val pending: Boolean = true,
)

@Entity(tableName = "suggestion_settings")
data class SuggestionSettingsEntity(
    @PrimaryKey val ownerId: String,
    val weekdayTime: String = "19:00",
    val weekendTime: String = "19:00",
    val updatedAt: String,
    val lastSyncedAt: String? = null,
    val pending: Boolean = true,
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE ownerId = :ownerId AND deletedAt IS NULL ORDER BY startDate, time")
    fun observeActive(ownerId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE ownerId = :ownerId")
    suspend fun all(ownerId: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE ownerId = :ownerId")
    fun observeAll(ownerId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE ownerId = :ownerId AND id = :id LIMIT 1")
    suspend fun find(ownerId: String, id: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE ownerId = :ownerId AND pending = 1")
    suspend fun pending(ownerId: String): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ReminderEntity)

    @Query("UPDATE reminders SET pending = 0, lastSyncedAt = :stamp WHERE id = :id AND updatedAt = :stamp")
    suspend fun markSynced(id: String, stamp: String)

    @Query("SELECT * FROM reminder_occurrences WHERE ownerId = :ownerId ORDER BY occurredAt DESC")
    fun observeOccurrences(ownerId: String): Flow<List<OccurrenceEntity>>

    @Query("SELECT * FROM reminder_occurrences WHERE ownerId = :ownerId")
    suspend fun allOccurrences(ownerId: String): List<OccurrenceEntity>

    @Query("SELECT * FROM reminder_occurrences WHERE ownerId = :ownerId AND id = :id LIMIT 1")
    suspend fun findOccurrence(ownerId: String, id: String): OccurrenceEntity?

    @Query("SELECT * FROM reminder_occurrences WHERE ownerId = :ownerId AND pending = 1")
    suspend fun pendingOccurrences(ownerId: String): List<OccurrenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOccurrence(item: OccurrenceEntity)

    @Query("UPDATE reminder_occurrences SET pending = 0, lastSyncedAt = :stamp WHERE id = :id AND updatedAt = :stamp")
    suspend fun markOccurrenceSynced(id: String, stamp: String)

    @Query("SELECT * FROM media_items WHERE ownerId = :ownerId")
    suspend fun allMedia(ownerId: String): List<MediaEntity>

    @Query("SELECT * FROM media_items WHERE ownerId = :ownerId AND deletedAt IS NULL ORDER BY title COLLATE NOCASE")
    fun observeMedia(ownerId: String): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media_items WHERE ownerId = :ownerId AND id = :id LIMIT 1")
    suspend fun findMedia(ownerId: String, id: String): MediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedia(item: MediaEntity)

    @Query("UPDATE media_items SET pending = 0, lastSyncedAt = :stamp WHERE id = :id AND updatedAt = :stamp")
    suspend fun markMediaSynced(id: String, stamp: String)

    @Query("SELECT * FROM suggestion_settings WHERE ownerId = :ownerId LIMIT 1")
    suspend fun settings(ownerId: String): SuggestionSettingsEntity?

    @Query("SELECT * FROM suggestion_settings WHERE ownerId = :ownerId LIMIT 1")
    fun observeSettings(ownerId: String): Flow<SuggestionSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(item: SuggestionSettingsEntity)

    @Query("DELETE FROM reminders WHERE ownerId = :ownerId")
    suspend fun deleteReminders(ownerId: String)

    @Query("DELETE FROM reminder_occurrences WHERE ownerId = :ownerId")
    suspend fun deleteOccurrences(ownerId: String)

    @Query("DELETE FROM media_items WHERE ownerId = :ownerId")
    suspend fun deleteMedia(ownerId: String)

    @Query("DELETE FROM suggestion_settings WHERE ownerId = :ownerId")
    suspend fun deleteSettings(ownerId: String)

    @Query("UPDATE suggestion_settings SET pending = 0, lastSyncedAt = :stamp WHERE ownerId = :ownerId AND updatedAt = :stamp")
    suspend fun markSettingsSynced(ownerId: String, stamp: String)
}

@Database(
    entities = [ReminderEntity::class, OccurrenceEntity::class, MediaEntity::class, SuggestionSettingsEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ReminderDatabase : RoomDatabase() {
    abstract fun dao(): ReminderDao

    companion object {
        @Volatile private var instance: ReminderDatabase? = null

        fun get(context: Context): ReminderDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ReminderDatabase::class.java, "reminder.db")
                .build().also { instance = it }
        }
    }
}
