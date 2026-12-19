package com.studypur.quizx.app

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Offline emulator only: no authentication requests, real users, or provider calls. */
@RunWith(AndroidJUnit4::class)
class StartupSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun signedOutLaunchOffersGoogleOnly() {
        compose.mainClock.autoAdvance = false
        compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeBy(50)
            compose.onAllNodes(androidx.compose.ui.test.hasText("Login")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Login").assertIsDisplayed()
        compose.onNodeWithText("Continue with Google").assertIsDisplayed()
        compose.onNodeWithText("Phone").assertDoesNotExist()
        compose.onNodeWithText("Email").assertDoesNotExist()
        compose.onNodeWithText("Email Address").assertDoesNotExist()
        compose.onNodeWithText("Send OTP").assertDoesNotExist()
    }
}

/** Exercises the exact indeterminate Material3 widget from the crash stack. */
@RunWith(AndroidJUnit4::class)
class StartupProgressSmokeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun indeterminateProgressComposes() {
        compose.setContent { CircularProgressIndicator() }
        compose.waitForIdle()
    }
}
