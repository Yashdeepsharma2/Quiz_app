package com.studypur.quizx.ui.state

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.studypur.quizx.ui.theme.QuizXTheme
import org.junit.Rule
import org.junit.Test

/**
 * Smoke tests for [ForceUpdateScreen]. The gate is a stateless
 * Composable so these tests don't need Hilt or Firebase — they
 * exercise the rendering + click contract directly.
 */
class ForceUpdateGateTest {

    @Rule @JvmField val composeRule = createComposeRule()

    @Test fun forceUpdate_rendersTitleMessageAndAction() {
        composeRule.setContent {
            QuizXTheme {
                ForceUpdateScreen(
                    title = "Update required",
                    message = "A new version is available.",
                    onUpdateClick = {}
                )
            }
        }
        composeRule.onNodeWithText("Update required").assertIsDisplayed()
        composeRule.onNodeWithText("A new version is available.").assertIsDisplayed()
        composeRule.onNodeWithText("Update now").assertIsDisplayed()
    }

    @Test fun forceUpdate_clickInvokesCallback() {
        var clicks = 0
        composeRule.setContent {
            QuizXTheme {
                ForceUpdateScreen(
                    title = "Update required",
                    message = "Tap to update.",
                    onUpdateClick = { clicks += 1 }
                )
            }
        }
        composeRule.onNodeWithText("Update now").performClick()
        assert(clicks == 1) { "Expected exactly one update click, got $clicks" }
    }
}
