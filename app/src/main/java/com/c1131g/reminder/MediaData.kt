package com.c1131g.reminder

import android.content.Context
import androidx.room.withTransaction
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

data class MediaImportSummary(val added: Int, val duplicates: Int, val errors: List<String>)
data class DailySuggestion(val date: LocalDate, val item: MediaEntity)

fun suggestionType(date: LocalDate): String =
    if (date.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) "SERIES" else "MOVIE"

fun pickUnwatched(items: List<MediaEntity>, type: String, random: Random, excluding: String? = null): MediaEntity? {
    val candidates = items.filter { it.deletedAt == null && it.watchedAt == null && it.mediaType == type && it.id != excluding }
    val leastShown = candidates.minOfOrNull(MediaEntity::suggestionCycle) ?: return null
    return candidates.filter { it.suggestionCycle == leastShown }.random(random)
}

object MediaData {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pickMutex = Mutex()
    private var observer: Job? = null
    private var visibleOwner: String? = null
    private val mutableItems = MutableStateFlow<List<MediaEntity>>(emptyList())
    val items = mutableItems.asStateFlow()
    private val mutableSettings = MutableStateFlow<SuggestionSettingsEntity?>(null)
    val settings = mutableSettings.asStateFlow()
    private val mutableSuggestion = MutableStateFlow<DailySuggestion?>(null)
    val suggestion = mutableSuggestion.asStateFlow()

    suspend fun showOwner(context: Context, ownerId: String?) {
        observer?.cancel()
        observer = null
        visibleOwner = ownerId
        if (ownerId == null) {
            mutableItems.value = emptyList()
            mutableSettings.value = null
            mutableSuggestion.value = null
            MediaSuggestionAlarms.cancel(context)
            return
        }
        val dao = ReminderDatabase.get(context).dao()
        mutableItems.value = dao.allMedia(ownerId).filter { it.deletedAt == null }
        mutableSettings.value = dao.settings(ownerId)
        restoreSuggestion(context, ownerId, mutableItems.value)
        MediaSuggestionAlarms.schedule(context, ownerId, mutableSettings.value)
        observer = scope.launch {
            launch {
                dao.observeMedia(ownerId).collect { rows ->
                    if (visibleOwner == ownerId) {
                        mutableItems.value = rows
                        restoreSuggestion(context, ownerId, rows)
                    }
                }
            }
            launch {
                dao.observeSettings(ownerId).collect { row ->
                    if (visibleOwner == ownerId) {
                        mutableSettings.value = row
                        MediaSuggestionAlarms.schedule(context, ownerId, row)
                    }
                }
            }
        }
    }

    private fun preferences(context: Context) = context.getSharedPreferences("media-suggestion", Context.MODE_PRIVATE)

    private fun restoreSuggestion(context: Context, ownerId: String, rows: List<MediaEntity>) {
        val pref = preferences(context)
        val date = pref.getString("date-$ownerId", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val id = pref.getString("id-$ownerId", null)
        mutableSuggestion.value = if (date == LocalDate.now()) {
            rows.firstOrNull { it.id == id }?.let { DailySuggestion(date, it) }
        } else null
    }

    suspend fun save(context: Context, ownerId: String, existingId: String?, type: String, title: String, tags: List<String>) {
        require(type in setOf("MOVIE", "SERIES"))
        require(title.isNotBlank() && title.length <= 240)
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val old = existingId?.let { db.dao().findMedia(ownerId, it) }
            require(db.dao().allMedia(ownerId).none { it.deletedAt == null && it.id != old?.id &&
                duplicateKey(it.mediaType, it.title) == duplicateKey(type, title) }) {
                "This title is already in your library."
            }
            db.dao().upsertMedia((old ?: MediaEntity(UUID.randomUUID().toString(), ownerId, type, title,
                updatedAt = Instant.now().toString())).copy(
                mediaType = type, title = title.trim(), tagsJson = JSONArray(tags).toString(),
                updatedAt = Instant.now().toString(), deletedAt = null, pending = true,
            ))
        }
        ReminderSync.schedule(context)
    }

    suspend fun importCsv(context: Context, ownerId: String, csv: String): MediaImportSummary {
        val parsed = MediaCsv.parse(csv)
        if (parsed.rows.isEmpty()) return MediaImportSummary(0, 0, parsed.errors)
        val db = ReminderDatabase.get(context)
        var added = 0
        var duplicates = 0
        db.withTransaction {
            val known = db.dao().allMedia(ownerId).filter { it.deletedAt == null }
                .mapTo(mutableSetOf()) { duplicateKey(it.mediaType, it.title) }
            parsed.rows.forEach { row ->
                if (!known.add(duplicateKey(row.type, row.title))) {
                    duplicates++
                } else {
                    db.dao().upsertMedia(MediaEntity(
                        UUID.randomUUID().toString(), ownerId, row.type, row.title,
                        JSONArray(row.tags).toString(), updatedAt = Instant.now().toString(),
                    ))
                    added++
                }
            }
        }
        if (added > 0) ReminderSync.schedule(context)
        return MediaImportSummary(added, duplicates, parsed.errors)
    }

    private fun duplicateKey(type: String, title: String) = "$type:${title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")}"

    suspend fun markWatched(context: Context, ownerId: String, id: String, rating: Int, review: String) {
        require(rating in 1..5)
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val old = db.dao().findMedia(ownerId, id) ?: return@withTransaction
            if (old.deletedAt != null) return@withTransaction
            db.dao().upsertMedia(old.copy(
                watchedAt = old.watchedAt ?: Instant.now().toString(), rating = rating,
                reviewNote = review.trim(), updatedAt = Instant.now().toString(), pending = true,
            ))
        }
        ReminderSync.schedule(context)
    }

    suspend fun delete(context: Context, ownerId: String, id: String) {
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val old = db.dao().findMedia(ownerId, id) ?: return@withTransaction
            val stamp = Instant.now().toString()
            db.dao().upsertMedia(old.copy(deletedAt = stamp, updatedAt = stamp, pending = true))
        }
        ReminderSync.schedule(context)
    }

    suspend fun saveTimes(context: Context, ownerId: String, weekday: LocalTime, weekend: LocalTime) {
        val db = ReminderDatabase.get(context)
        db.withTransaction {
            val old = db.dao().settings(ownerId)
            db.dao().upsertSettings((old ?: SuggestionSettingsEntity(ownerId, updatedAt = Instant.now().toString()))
                .copy(weekdayTime = weekday.toString(), weekendTime = weekend.toString(),
                    updatedAt = Instant.now().toString(), pending = true))
        }
        MediaSuggestionAlarms.schedule(context, ownerId, db.dao().settings(ownerId))
        ReminderSync.schedule(context)
    }

    suspend fun suggestToday(context: Context, ownerId: String, date: LocalDate = LocalDate.now(), random: Random = Random.Default, another: Boolean = false): MediaEntity? = pickMutex.withLock {
        val db = ReminderDatabase.get(context)
        val pref = preferences(context)
        var current: String? = null
        if (pref.getString("date-$ownerId", null) == date.toString()) {
            val existing = pref.getString("id-$ownerId", null)?.let { db.dao().findMedia(ownerId, it) }
            if (existing != null && existing.deletedAt == null && existing.watchedAt == null) {
                // A repeat call keeps today's pick; "pick another" swaps it for a different title.
                if (!another) return@withLock existing
                current = existing.id
            }
        }
        val chosen = db.withTransaction {
            val selection = pickUnwatched(db.dao().allMedia(ownerId), suggestionType(date), random, excluding = current) ?: return@withTransaction null
            db.dao().upsertMedia(selection.copy(suggestionCycle = selection.suggestionCycle + 1,
                updatedAt = Instant.now().toString(), pending = true))
            selection.copy(suggestionCycle = selection.suggestionCycle + 1)
        }
        if (chosen != null) {
            pref.edit().putString("date-$ownerId", date.toString()).putString("id-$ownerId", chosen.id).apply()
            if (date == LocalDate.now()) mutableSuggestion.value = DailySuggestion(date, chosen)
            ReminderSync.schedule(context)
        }
        chosen
    }

    /** Removes today's pick from the screen; the title stays in the unwatched list. */
    fun clearSuggestion(context: Context, ownerId: String) {
        preferences(context).edit().remove("date-$ownerId").remove("id-$ownerId").apply()
        mutableSuggestion.value = null
    }

    fun scheduledTime(settings: SuggestionSettingsEntity?, date: LocalDate): LocalDateTime {
        val raw = if (suggestionType(date) == "MOVIE") settings?.weekdayTime else settings?.weekendTime
        val time = raw?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(19, 0)
        return date.atTime(time)
    }
}
