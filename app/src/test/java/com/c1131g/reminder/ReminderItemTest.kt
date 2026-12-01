package com.c1131g.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class ReminderItemTest {
    private fun item(date: String, rule: RepeatRule, mask: Int = 0) = ReminderItem(
        id = "one", ownerId = "owner", title = "Test", kind = ReminderKind.CUSTOM,
        note = "", tags = emptyList(), startDate = LocalDate.parse(date),
        time = LocalTime.of(8, 0), repeat = rule, weekdayMask = mask,
    )

    @Test fun oneTimeCompletionRemovesOccurrence() {
        val once = item("2026-12-01", RepeatRule.ONCE)
        assertEquals("2026-12-01T08:00", once.nextDue().toString())
        assertNull(once.copy(completedThrough = once.startDate).nextDue())
    }

    @Test fun selectedWeekdaysSkipUnselectedDays() {
        val mondayWednesday = item("2026-12-01", RepeatRule.WEEKDAYS, weekdayMask(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)))
        assertEquals("2026-12-02T08:00", mondayWednesday.nextDue().toString())
        assertEquals("2026-12-07T08:00", mondayWednesday.copy(completedThrough = LocalDate.parse("2026-12-02")).nextDue().toString())
    }

    @Test fun monthlyEndOfMonthClampsAndYearlyLeapDayClamps() {
        val monthly = item("2026-01-31", RepeatRule.MONTHLY).copy(completedThrough = LocalDate.parse("2026-01-31"))
        assertEquals("2026-02-28T08:00", monthly.nextDue().toString())
        val leapBirthday = item("2024-02-29", RepeatRule.YEARLY).copy(completedThrough = LocalDate.parse("2024-02-29"))
        assertEquals("2025-02-28T08:00", leapBirthday.nextDue().toString())
    }

    @Test fun weeklyCompletionAdvancesToNextWeek() {
        val weekly = item("2026-12-01", RepeatRule.WEEKLY).copy(completedThrough = LocalDate.parse("2026-12-01"))
        assertEquals("2026-12-08T08:00", weekly.nextDue().toString())
    }

    @Test fun dailyCompletionAdvancesToTomorrow() {
        val daily = item("2026-12-01", RepeatRule.DAILY).copy(completedThrough = LocalDate.parse("2026-12-01"))
        assertEquals("2026-12-02T08:00", daily.nextDue().toString())
    }

    @Test fun oldBirthYearStillSchedulesCurrentOrNextBirthday() {
        val birthday = item("1988-06-10", RepeatRule.YEARLY).copy(kind = ReminderKind.BIRTHDAY)
        assertEquals("2026-06-10T08:00", birthday.nextDue(LocalDate.parse("2026-06-01")).toString())
        assertEquals("2027-06-10T08:00", birthday.nextDue(LocalDate.parse("2026-06-11")).toString())
        assertEquals("2027-06-10T08:00", birthday.copy(completedThrough = LocalDate.parse("2026-06-10"))
            .nextDue(LocalDate.parse("2026-06-10")).toString())
    }

    @Test fun leapDayBirthdayClampsInOrdinaryYear() {
        val birthday = item("2000-02-29", RepeatRule.YEARLY).copy(kind = ReminderKind.BIRTHDAY)
        assertEquals("2027-02-28T08:00", birthday.nextDue(LocalDate.parse("2026-03-01")).toString())
    }
}
