package com.c1131g.reminder

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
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
            compose.setContent { MaterialTheme { WatchScreen(owner, {}) } }
            compose.onNodeWithText("Add title").performClick()
            compose.onNodeWithText("Title").performTextInput("Phase Four Film")
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithText("Phase Four Film").assertIsDisplayed()
            compose.onNodeWithText("Mark watched").performClick()
            compose.onNodeWithText("4").performClick()
            compose.onNodeWithText("Review note (optional)").performTextInput("A good watch")
            compose.onNodeWithText("Save review").performClick()
            compose.onNodeWithText("Watched").performClick()
            compose.onNodeWithText("A good watch").assertIsDisplayed()
        } finally {
            runBlocking { MediaData.showOwner(context, null) }
        }
    }
}
