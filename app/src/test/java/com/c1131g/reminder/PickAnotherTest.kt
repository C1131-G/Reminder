package com.c1131g.reminder

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickAnotherTest {
    private fun movie(id: String, cycle: Int = 0) =
        MediaEntity(id, "owner", "MOVIE", id, suggestionCycle = cycle, updatedAt = "2026-01-01T00:00:00Z")

    @Test
    fun skipsTheTitleAlreadyPicked() {
        val items = listOf(movie("a"), movie("b"))
        repeat(20) { assertEquals("b", pickUnwatched(items, "MOVIE", Random(it), excluding = "a")?.id) }
    }

    @Test
    fun returnsNothingWhenThePickIsTheOnlyTitle() {
        assertNull(pickUnwatched(listOf(movie("a")), "MOVIE", Random(1), excluding = "a"))
    }
}
