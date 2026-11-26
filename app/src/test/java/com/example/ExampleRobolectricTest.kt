package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.presentation.camera.CameraPermissionScreen
import com.example.ui.theme.SightGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SightGuard AI", appName)
    }

    @Test
    fun `camera permission screen exposes accessible enable camera button`() {
        composeTestRule.setContent {
            SightGuardTheme {
                CameraPermissionScreen(
                    permanentlyDenied = false,
                    onRequestCameraPermission = {},
                    onOpenDeviceSettings = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("enable_camera_button").assertIsDisplayed()
    }
}
