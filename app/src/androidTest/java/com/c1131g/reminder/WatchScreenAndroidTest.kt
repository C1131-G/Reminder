package com.c1131g.reminder

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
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

    /** The save is asynchronous and the row can sit below the fold, so wait until the list can scroll to it. */
    private fun scrollToRow(description: String) {
        compose.waitUntil(5_000) {
            runCatching { compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(description)) }.isSuccess
        }
    }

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
            scrollToRow("Mark Phase Four Film watched")
            compose.onNodeWithContentDescription("Mark Phase Four Film watched").performClick()
            compose.onNodeWithText("4").performClick()
            compose.onNodeWithContentDescription("Review note (optional)").performTextInput("A good watch")
            compose.onNodeWithText("Save review").performScrollTo().performClick()
            scrollToRow("Edit review of Phase Four Film")
            compose.onNodeWithText("A good watch").assertIsDisplayed()
        } finally {
            runBlocking { MediaData.showOwner(context, null) }
        }
    }
}
