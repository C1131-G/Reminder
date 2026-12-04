package com.c1131g.reminder

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTextTest {
    @Test
    fun watchedTitleSharesRatingAndReview() {
        assertEquals(
            "Heat\nMovie · 1995 · Crime\nMy rating: ★★★★☆\nGreat city shootout",
            shareText("Heat", "MOVIE", listOf("1995", "Crime"), 4, "Great city shootout"),
        )
    }

    @Test
    fun unwatchedTitleSharesOnlyWhatItIs() {
        assertEquals("Dark\nSeries", shareText("Dark", "SERIES", emptyList(), null, ""))
    }
}
