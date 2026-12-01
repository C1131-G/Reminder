package com.c1131g.reminder

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class ReminderKind { CUSTOM, WATCH, FRIEND, BIRTHDAY }

enum class RepeatRule { ONCE, DAILY, WEEKLY, WEEKDAYS, MONTHLY, YEARLY }

data class ReminderItem(
    val id: String,
    val ownerId: String,
    val title: String,
    val kind: ReminderKind,
    val note: String,
    val tags: List<String>,
    val startDate: LocalDate,
    val time: LocalTime,
    val repeat: RepeatRule,
    val weekdayMask: Int = 0,
    val completedThrough: LocalDate? = null,
    val snoozedUntilMillis: Long? = null,
)

fun ReminderItem.displayTitle(): String =
    if (kind == ReminderKind.FRIEND && !title.trim().startsWith("Call ", ignoreCase = true)) "Call ${title.trim()}" else title

fun ReminderItem.nextDue(today: LocalDate = LocalDate.now()): LocalDateTime? {
    if (repeat == RepeatRule.ONCE) return if (completedThrough == null) startDate.atTime(time) else null
    if (kind == ReminderKind.BIRTHDAY && repeat == RepeatRule.YEARLY) {
        val first = maxOf(startDate, today, completedThrough?.plusDays(1) ?: startDate)
        for (year in first.year..first.year + 1) {
            val month = startDate.month
            val day = minOf(startDate.dayOfMonth, month.length(java.time.Year.isLeap(year.toLong())))
            val date = LocalDate.of(year, month, day)
            if (!date.isBefore(first)) return date.atTime(time)
        }
        return null
    }
    val first = maxOf(startDate, completedThrough?.plusDays(1) ?: startDate)
    for (offset in 0 until 366 * 5) {
        val date = first.plusDays(offset.toLong())
        val matches = when (repeat) {
            RepeatRule.ONCE -> false
            RepeatRule.DAILY -> true
            RepeatRule.WEEKLY -> date.dayOfWeek == startDate.dayOfWeek
            RepeatRule.WEEKDAYS -> weekdayMask and (1 shl (date.dayOfWeek.value - 1)) != 0
            RepeatRule.MONTHLY -> date.dayOfMonth == minOf(startDate.dayOfMonth, date.lengthOfMonth())
            RepeatRule.YEARLY -> date.month == startDate.month && date.dayOfMonth == minOf(startDate.dayOfMonth, date.lengthOfMonth())
        }
        if (matches) return date.atTime(time)
    }
    return null
}

fun ReminderItem.alertAt(now: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
    val due = nextDue() ?: return null
    val snoozed = snoozedUntilMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime() }
    return if (snoozed != null && snoozed.isAfter(due)) snoozed else due
}

fun weekdayMask(days: Collection<DayOfWeek>): Int = days.fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }
