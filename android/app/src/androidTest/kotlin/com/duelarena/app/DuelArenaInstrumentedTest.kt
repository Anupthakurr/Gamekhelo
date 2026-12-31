package com.duelarena.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented Compose UI & OpenGL smoke tests executed on physical Android device / emulator.
 */
class DuelArenaInstrumentedTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun awaitHomeReady() {
        val introDesc = "DuelArena intro. Tap to skip."
        if (rule.onAllNodesWithContentDescription(introDesc).fetchSemanticsNodes().isNotEmpty()) {
            runCatching { rule.onNodeWithContentDescription(introDesc).performClick() }
        }
        rule.waitUntil(timeoutMillis = 6000L) {
            rule.onAllNodesWithContentDescription(introDesc).fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("BOARD GAMES").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun offlineHomeStartsPassAndPlayAndAcceptsBoardMove() {
        awaitHomeReady()
        rule.onNodeWithText("BOARD GAMES").assertIsDisplayed()
        rule.onNodeWithContentDescription("Ember Pass Mountain Racing. Tap to open racing mode selection.").assertIsDisplayed()

        rule.onNodeWithText("GRID DUEL", ignoreCase = true).performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 5000L) {
            rule.onAllNodesWithText("Pass and Play", ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("Pass and Play", ignoreCase = true).performScrollTo().performClick()
        rule.waitForIdle()

        // Confirm overwrite cleanly if an unfinished Grid Duel save already exists on device
        if (rule.onAllNodesWithText("START NEW").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("START NEW").performClick()
        }
        rule.waitUntil(timeoutMillis = 5000L) {
            rule.onAllNodesWithContentDescription("Row 4, column 4, empty").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithContentDescription("Row 4, column 4, empty").performClick()
        rule.waitUntil(timeoutMillis = 3000L) {
            rule.onAllNodesWithContentDescription("Row 4, column 4, Vermilion ring, last move").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Row 4, column 4, Vermilion ring, last move").assertIsDisplayed()
    }

    @Test
    fun emberPassBannerOpensMenuLaunchesTimeTrialAndPausesCleanly() {
        awaitHomeReady()
        rule.onNodeWithContentDescription("Ember Pass Mountain Racing. Tap to open racing mode selection.")
            .performScrollTo()
            .performClick()

        rule.waitUntil(timeoutMillis = 5000L) {
            rule.onAllNodesWithText("TIME TRIAL", ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("TIME TRIAL", ignoreCase = true).performClick()
        rule.onNodeWithText("LAKE ASAHI", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("START TRIAL  >>", ignoreCase = true).performClick()

        rule.waitUntil(timeoutMillis = 6000L) {
            rule.onAllNodesWithText("KM/H").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("KM/H").assertIsDisplayed()
        rule.onNodeWithContentDescription("Steer left").assertIsDisplayed()
        rule.onNodeWithContentDescription("Steer right").assertIsDisplayed()
        rule.onNodeWithContentDescription("BRAKE").assertIsDisplayed()
        rule.onNodeWithContentDescription("BOOST").assertIsDisplayed()

        rule.onNodeWithContentDescription("Pause race").performClick()
        rule.waitUntil(timeoutMillis = 5000L) {
            rule.onAllNodesWithText("PAUSED").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("EXIT TO ARENA").performClick()
        rule.waitUntil(timeoutMillis = 5000L) {
            rule.onAllNodesWithText("BOARD GAMES").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("BOARD GAMES").assertIsDisplayed()
    }
}
