package com.c1131g.reminder

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Local Phase 2 data. Each Supabase user has a separate private file. */
object ReminderData {
    private var visibleOwner: String? = null
    private val mutableItems = MutableStateFlow<List<ReminderItem>>(emptyList())
    val items = mutableItems.asStateFlow()

    @Synchronized
    fun showOwner(context: Context, ownerId: String?) {
        if (ownerId == null) mutableItems.value.forEach { ReminderAlarms.cancel(context, it.id); ReminderAlarms.dismiss(context, it.id) }
        visibleOwner = ownerId
        mutableItems.value = if (ownerId == null) emptyList() else read(context, ownerId)
        if (ownerId != null) ReminderAlarms.scheduleAll(context, mutableItems.value)
    }

    @Synchronized
    fun all(context: Context, ownerId: String): List<ReminderItem> = read(context, ownerId)

    @Synchronized
    fun upsert(context: Context, item: ReminderItem) {
        val next = read(context, item.ownerId).filterNot { it.id == item.id } + item
        write(context, item.ownerId, next)
        publish(item.ownerId, next)
        ReminderAlarms.schedule(context, item)
    }

    @Synchronized
    fun delete(context: Context, ownerId: String, id: String) {
        val next = read(context, ownerId).filterNot { it.id == id }
        write(context, ownerId, next)
        publish(ownerId, next)
        ReminderAlarms.cancel(context, id)
        ReminderAlarms.dismiss(context, id)
    }

    @Synchronized
    fun complete(context: Context, ownerId: String, id: String) {
        val original = read(context, ownerId).firstOrNull { it.id == id } ?: return
        val due = original.nextDue() ?: return
        val through = if (original.repeat == RepeatRule.ONCE) due.toLocalDate() else maxOf(due.toLocalDate(), LocalDate.now())
        upsert(context, original.copy(completedThrough = through, snoozedUntilMillis = null))
        ReminderAlarms.dismiss(context, id)
    }

    @Synchronized
    fun snooze(context: Context, ownerId: String, id: String) {
        val original = read(context, ownerId).firstOrNull { it.id == id } ?: return
        if (original.nextDue() == null) return
        upsert(context, original.copy(snoozedUntilMillis = System.currentTimeMillis() + 15 * 60_000L))
        ReminderAlarms.dismiss(context, id)
    }

    private fun publish(ownerId: String, next: List<ReminderItem>) {
        if (visibleOwner == ownerId) mutableItems.value = next
    }

    private fun file(context: Context, ownerId: String): File {
        val safeId = UUID.fromString(ownerId).toString()
        return context.filesDir.resolve("reminders-$safeId.json")
    }

    private fun read(context: Context, ownerId: String): List<ReminderItem> = try {
        val array = JSONArray(file(context, ownerId).bufferedReader().use { it.readText() })
        (0 until array.length()).mapNotNull { index ->
            runCatching {
                val row = array.getJSONObject(index)
                ReminderItem(
                    id = row.getString("id"), ownerId = ownerId,
                    title = row.getString("title"), kind = ReminderKind.valueOf(row.getString("kind")),
                    note = row.optString("note"),
                    tags = row.optJSONArray("tags")?.let { tags -> (0 until tags.length()).map(tags::getString) } ?: emptyList(),
                    startDate = LocalDate.parse(row.getString("date")), time = LocalTime.parse(row.getString("time")),
                    repeat = RepeatRule.valueOf(row.getString("repeat")), weekdayMask = row.optInt("weekdays"),
                    completedThrough = row.optString("completed").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    snoozedUntilMillis = row.optLong("snoozed").takeIf { it > 0 },
                )
            }.getOrNull()
        }
    } catch (_: java.io.FileNotFoundException) {
        emptyList()
    }

    private fun write(context: Context, ownerId: String, items: List<ReminderItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("title", item.title); put("kind", item.kind.name)
                put("note", item.note); put("tags", JSONArray(item.tags))
                put("date", item.startDate.toString()); put("time", item.time.toString())
                put("repeat", item.repeat.name); put("weekdays", item.weekdayMask)
                put("completed", item.completedThrough?.toString() ?: "")
                put("snoozed", item.snoozedUntilMillis ?: 0)
            })
        }
        val target = file(context, ownerId)
        val temporary = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(array.toString().toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } else {
            check(temporary.renameTo(target)) { "Could not replace reminder file" }
        }
    }
}
