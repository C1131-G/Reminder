package com.c1131g.reminder

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WatchScreenAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun addMovieAndSaveWatchedReview() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = UUID.randomUUID().toString()
        runBlocking { MediaData.showOwner(context, owner) }
        try {
            compose.setContent { CremTheme { WatchScreen(owner, {}) } }
            compose.onNodeWithText("Add title").performClick()
            compose.onNodeWithContentDescription("Title").performTextInput("Phase Four Film")
            compose.onNodeWithText("Save").performClick()
            // The save is asynchronous: wait for the saved row, not just the text still in the closing sheet.
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription("Mark Phase Four Film watched").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Mark Phase Four Film watched").performClick()
            compose.onNodeWithText("4").performClick()
            compose.onNodeWithContentDescription("Review note (optional)").performTextInput("A good watch")
            compose.onNodeWithText("Save review").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription("Edit review of Phase Four Film").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("A good watch").assertIsDisplayed()
        } finally {
            runBlocking { MediaData.showOwner(context, null) }
        }
    }
}
