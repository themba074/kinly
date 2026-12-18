package com.kinly.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kinly.app.presentation.BackendStatusUiState
import com.kinly.app.presentation.AuthUiState
import com.kinly.app.presentation.CircleUiState
import com.kinly.app.circles.CircleRole
import com.kinly.app.circles.CircleSummary
import com.kinly.app.ui.theme.KinlyTheme
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class KinlyShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun availableStateIsNamedAndVisible() {
        composeRule.setContent {
            KinlyTheme {
                KinlyShell(BackendStatusUiState.Available, onRetry = {})
            }
        }

        composeRule.onNodeWithContentDescription("Kinly service status").assertIsDisplayed()
        composeRule.onNodeWithText("Available").assertIsDisplayed()
        composeRule.onNodeWithText("Joining or selecting a circle does not start location sharing. Location, notification, and safety features are not available in this build.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Map unavailable in this build").assertIsDisplayed()
        composeRule.onNodeWithText("Places").assertDoesNotExist()
    }

    @Test
    fun unavailableStateOffersRetry() {
        var retried = false
        composeRule.setContent {
            KinlyTheme {
                KinlyShell(BackendStatusUiState.Unavailable, onRetry = { retried = true })
            }
        }

        composeRule.onNodeWithText("Retry").assertIsEnabled().performClick()
        assertTrue(retried)
    }

    @Test
    fun safetyTabCannotTriggerAnIncident() {
        composeRule.setContent {
            KinlyTheme {
                KinlyShell(BackendStatusUiState.Available, onRetry = {})
            }
        }

        composeRule.onNodeWithText("Safety").performClick()
        composeRule.onNodeWithText("Not available in this build. This area will be added through a separately approved feature.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("SOS").assertDoesNotExist()
    }

    @Test
    fun unconfiguredSignInIsLabeledWithoutAnAction() {
        composeRule.setContent {
            KinlyTheme {
                AuthStatusCard(
                    state = AuthUiState.NotConfigured,
                    onSignIn = {},
                    onSignOut = {},
                    onRetry = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Kinly sign-in status").assertIsDisplayed()
        composeRule.onNodeWithText("Sign-in not available in this build").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").assertDoesNotExist()
    }

    @Test
    fun signedOutAndSignedInActionsAreClear() {
        var started = false
        composeRule.setContent {
            KinlyTheme {
                AuthStatusCard(
                    state = AuthUiState.SignedOut,
                    onSignIn = { started = true },
                    onSignOut = {},
                    onRetry = {},
                )
            }
        }
        composeRule.onNodeWithText("Sign in").assertIsEnabled().performClick()
        assertTrue(started)
    }

    @Test
    fun revokedSessionIsTruthfulAndAccessible() {
        composeRule.setContent {
            KinlyTheme {
                AuthStatusCard(
                    state = AuthUiState.Revoked,
                    onSignIn = {},
                    onSignOut = {},
                    onRetry = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Kinly sign-in status").assertIsDisplayed()
        composeRule.onNodeWithText("Session revoked").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").assertIsEnabled()
    }

    @Test
    fun privateCircleCanBeSelectedAndDeleteRequiresConfirmation() {
        val circle = CircleSummary(java.util.UUID.randomUUID(), "Family care", CircleRole.OWNER)
        var selected: java.util.UUID? = null
        var deleted: java.util.UUID? = null
        composeRule.setContent {
            KinlyTheme {
                KinlyShell(
                    state = BackendStatusUiState.Available,
                    onRetry = {},
                    authState = AuthUiState.SignedIn("Adult"),
                    circleState = CircleUiState.Ready(listOf(circle), null),
                    onCircleSelect = { selected = it },
                    onCircleDelete = { deleted = it },
                )
            }
        }

        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Membership does not enable location sharing.").assertIsDisplayed()
        composeRule.onNodeWithText("Review invitation").assertIsDisplayed()
        composeRule.onNodeWithText("Select circle").performScrollTo().performClick()
        assertEquals(circle.id, selected)
        composeRule.onNodeWithText("Delete circle").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete circle?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(null, deleted)
        composeRule.onNodeWithText("Delete circle").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete circle", useUnmergedTree = true).performClick()
        assertEquals(circle.id, deleted)
    }
}
