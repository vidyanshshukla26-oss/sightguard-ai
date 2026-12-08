package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.core.audio.TtsStatus
import com.example.data.local.DetectionEventEntity
import com.example.domain.model.DiagnosticsSnapshot
import com.example.domain.model.SafetySettings
import com.example.presentation.sheets.DiagnosticsHistorySheet
import com.example.ui.theme.SightGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsHistoryConfirmationTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `history is cleared only after confirmation`() {
        var clearCount = 0
        composeTestRule.setContent {
            SightGuardTheme {
                DiagnosticsHistorySheet(
                    diagnostics = DiagnosticsSnapshot(),
                    ttsStatus = TtsStatus(),
                    safety = SafetySettings(),
                    history = listOf(
                        DetectionEventEntity(
                            category = "Chair",
                            direction = "AHEAD",
                            distanceMeters = null,
                            dangerLevel = "LOW",
                            timestampMs = 0L
                        )
                    ),
                    onToggleSaveHistory = {},
                    onClearHistory = { clearCount++ },
                    onExportHistory = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("CLEAR SAVED HISTORY (1)").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Clear saved detection history?").assertIsDisplayed()
        composeTestRule.onNodeWithText("CANCEL").performClick()
        assertEquals(0, clearCount)

        composeTestRule.onNodeWithText("CLEAR SAVED HISTORY (1)").performScrollTo().performClick()
        composeTestRule.onNodeWithText("CLEAR HISTORY").performClick()
        assertEquals(1, clearCount)
    }
}
