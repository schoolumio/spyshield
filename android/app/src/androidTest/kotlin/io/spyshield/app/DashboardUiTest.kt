package io.spyshield.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke test: the app launches and shows honest onboarding copy about limitations. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DashboardUiTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun onboardingStatesTheLimits() {
        hilt.inject()
        compose.waitUntil(5_000) { compose.onAllNodesWithTextSafe("Honest privacy visibility") }
        compose.onNodeWithText("Honest privacy visibility").assertExists()
    }
}

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextSafe(t: String) =
    onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
