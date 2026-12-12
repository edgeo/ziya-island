package com.example.ziya

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The child home and the review page are the only two destinations a child needs. */
@RunWith(AndroidJUnit4::class)
class TodayNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()
    // Ambient loops never reach Compose idleness; this test relies on waitForIdle().
    @Before fun disableAmbientMotion() { KidMotion.ambientEnabled = false }
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun homeAndReview_switchScreensAndKeepProgress() {
        val before = GameStore(context).progress
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onNodeWithTag("kid-home").assertExists()
            compose.onNodeWithTag("kid-home-card").assertExists()
            compose.onNodeWithTag("kid-home-start").assertIsEnabled()
            // Review exists for every child; whether it is enabled depends on saved progress.
            compose.onNodeWithTag("kid-home-review").assertExists()

            compose.onNodeWithTag("kid-home-speak").assertIsDisplayed().performClick()
            compose.onNodeWithTag("kid-home").assertExists()

            compose.onNodeWithTag("kid-settings").performClick()
            compose.onNodeWithText("设置 · 内容更新").assertExists()
            compose.onNodeWithText("关闭").performClick()
            compose.onNodeWithTag("kid-home").assertExists()
        }
        assertEquals(before, GameStore(context).progress)
    }
}
