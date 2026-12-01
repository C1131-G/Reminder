package com.c1131g.reminder

import android.content.Context
import androidx.work.testing.WorkManagerTestInitHelper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ReminderApplication::class)
class MediaCompanionTest {
    private lateinit var context: Context
    private val owner = UUID.randomUUID().toString()

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @Test fun csvAcceptsQuotedTagsAndRejectsInvalidRows() {
        val parsed = MediaCsv.parse("\uFEFFtype,title,tags\r\nmovie,\"A, Film\",\"drama, action\"\r\nseries,\"The \"\"Show\"\"\",comedy\r\nbook,Wrong,nope\r\n")
        assertEquals(2, parsed.rows.size)
        assertEquals("A, Film", parsed.rows[0].title)
        assertEquals(listOf("drama", "action"), parsed.rows[0].tags)
        assertEquals("The \"Show\"", parsed.rows[1].title)
        assertEquals(1, parsed.errors.size)
        assertTrue(MediaCsv.parse("type,title\nmovie,\"unfinished").errors.isNotEmpty())
    }

    @Test fun importSkipsExistingAndRepeatedTitlesThenSavesReview() = runBlocking {
        val first = MediaData.importCsv(context, owner, "type,title,tags\nmovie,Arrival,sci-fi\nseries,Dark,thriller\nmovie, arrival ,different\n")
        assertEquals(2, first.added)
        assertEquals(1, first.duplicates)
        val second = MediaData.importCsv(context, owner, "type,title\nMOVIE,ARRIVAL\nSERIES,Dark\n")
        assertEquals(0, second.added)
        assertEquals(2, second.duplicates)
        val movie = ReminderDatabase.get(context).dao().allMedia(owner).single { it.mediaType == "MOVIE" }
        MediaData.markWatched(context, owner, movie.id, 4, "Would watch again")
        val reviewed = ReminderDatabase.get(context).dao().findMedia(owner, movie.id)!!
        assertTrue(reviewed.watchedAt != null)
        assertEquals(4, reviewed.rating)
        assertEquals("Would watch again", reviewed.reviewNote)
    }

    @Test fun weekdayAndWeekendUseDifferentPoolsAndDoNotRepeatWithinCycle() = runBlocking {
        MediaData.importCsv(context, owner, "type,title\nMOVIE,First film\nMOVIE,Second film\nSERIES,First show\n")
        val monday = LocalDate.of(2026, 12, 7)
        val first = MediaData.suggestToday(context, owner, monday)!!
        val sameDay = MediaData.suggestToday(context, owner, monday)!!
        val second = MediaData.suggestToday(context, owner, monday.plusDays(1))!!
        val third = MediaData.suggestToday(context, owner, monday.plusDays(2))!!
        val weekend = MediaData.suggestToday(context, owner, monday.plusDays(5))!!
        assertEquals(first.id, sameDay.id)
        assertNotEquals(first.id, second.id)
        assertTrue(third.id in setOf(first.id, second.id))
        assertEquals("SERIES", weekend.mediaType)
        assertEquals(1, ReminderDatabase.get(context).dao().findMedia(owner, weekend.id)?.suggestionCycle)
    }

    @Test fun nextAlarmUsesConfiguredLocalMovieAndSeriesTimes() {
        val settings = SuggestionSettingsEntity(owner, "18:30", "20:15", "2026-12-01T10:00:00Z")
        val friday = LocalDateTime.of(2026, 12, 4, 19, 0)
        assertEquals(LocalDateTime.of(2026, 12, 5, 20, 15), nextSuggestionTime(friday, settings))
        assertEquals(LocalDateTime.of(2026, 12, 7, 18, 30),
            nextSuggestionTime(LocalDateTime.of(2026, 12, 6, 20, 16), settings))
        assertEquals(LocalTime.of(19, 0), MediaData.scheduledTime(null, friday.toLocalDate()).toLocalTime())
        assertFalse(suggestionType(friday.toLocalDate()) == "SERIES")
    }
}
